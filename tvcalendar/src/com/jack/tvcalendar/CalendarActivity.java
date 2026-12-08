package com.jack.tvcalendar;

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
 * 日历星期：小松鼠“栗栗”带着孩子认星期、月份和日历。日期全部用 java.util.Calendar 现算，不手写。
 * 七关（宝宝模式 3 关）：
 * - 星期火车：七节车厢按星期一到日的顺序挂好，◀ ▶ 选下一节，OK 挂上去，挂满火车开走。
 * - 缺了哪节：火车中间少了一节，选出缺的那节。
 * - 昨今明：撕日历的小松鼠问“明天 / 昨天 / 后天是星期几”，在一排星期里选。
 * - 十二个月：下一个月 / 上一个月是几月，哪个月是夏天，几月是什么季节。
 * - 每月几天：真实的月历，选这个月有几天、有几个星期三（闰年的二月也对）。
 * - 翻日历：在月历上找几号、问某一天是星期几、找第一个星期五。
 * - 生日会：小动物的生日是几月，两只小动物谁先过生日。
 * 答错只轻轻晃一下，连错两次高亮正确答案。
 */

public class CalendarActivity extends Activity {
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
        private static final String PREFS = "calendar", NAME = "日历星期", LV_PILL = "📅";
        private static final int ACCENT = 0xFF29B6F6, TITLE_COL = 0xFF0277BD;
        private static final String[] LV_ICON = {"🚂", "🚃", "昨今明", "12月", "30天", "📅", "🎂"};
        private static final String[] LV_NAME = {"星期火车", "缺了哪节", "昨今明", "十二个月", "每月几天", "翻日历", "生日会"};
        private static final String[] BABY_ICON = {"🚂", "昨今明", "12月"};
        private static final String[] BABY_NAME = {"星期火车", "昨今明", "十二个月"};
        private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "就是它！", "太聪明啦！"};
        private static final String[] NUM = new String[33];
        static { for (int i = 0; i < NUM.length; i++) NUM[i] = String.valueOf(i); }

        private static final int ASK = 0, RIGHT = 2;
        private static final int T_TRAIN = 0, T_MISSING = 1, T_YTD = 2, T_NEXT = 3, T_SEASONM = 4, T_SEASONOF = 5,
                T_DAYS = 6, T_COUNTWD = 7, T_FIND = 8, T_WEEKDAY = 9, T_FIRSTWD = 10, T_BMONTH = 11, T_BORDER = 12;
        private static final int LK_ROW = 0, LK_WEEK = 1, LK_MONTHS = 2, LK_DATES = 3, LK_HEAD = 4;
        private static final int[] WCOL = {0xFFEF5350, 0xFFFFA726, 0xFFF9A825, 0xFF66BB6A, 0xFF26C6DA, 0xFF42A5F5, 0xFFAB47BC};
        private static final int[] SCOL = {0xFF81C784, 0xFFFFB74D, 0xFFFF8A65, 0xFF64B5F6};
        private static final String[] SEMOJI = {"🌸", "☀️", "🍂", "❄️"};
        private static final float TRAIN_Y = 400, SHEET_X = 1000;
        private static final int[] BTN_COL = {0xFF42A5F5, 0xFFAB47BC, 0xFFFF7043};

        private final Critter squirrel = Critter.fox();
        private final Critter[] pets = {Critter.bear(), Critter.bunny(), Critter.cat(), Critter.dog(), Critter.chick(), Critter.mouse(), Critter.fox(), Critter.frog()};
        private final DashPathEffect dash = new DashPathEffect(new float[]{14, 10}, 0);

        private int qType, lk, nSel, sel, ci, ans, chosen, wrongs, phase, lastKey = -1, lastKey2 = -1;
        private float phaseT, qT, shakeT = 9, happyT = 9, oopsT = 9, curX, curY, curW, curH, rowCx, rowGap, rowY, pageT = 9;
        private float selSmooth;
        private boolean landed;
        // 题目数据
        private int slot, missing, today, off, month, dir, season, sy, sm, qDay, qWd, cnt, pet1, pet2, m1, d1, m2, d2, revealN, revealSounded, days, firstWd;
        private String qText = "", dayWord = "";
        private String oldBand = "", oldBig = "", oldSmall = "";
        private String band = "", big = "", small = "";
        private final int[] opts = new int[5];
        private final int[] deck = new int[8];
        private int deckN;

        private void initGame() {
            squirrel.body = 0xFFC68642; squirrel.belly = 0xFFFFF3E0; squirrel.inner = 0xFFE8B98A; squirrel.ears = Critter.EAR_BEAR;
            squirrel.snout = false; squirrel.rebuild(); squirrel.lookFront = true;
            for (Critter p : pets) p.lookFront = true;
        }

        private int perRound() { return level == 0 || (level == 1 && !baby) ? 7 : baby ? 5 : 8; }
        private boolean answered() { return phase == RIGHT; }

        // ------------------------------------------------------------ 出题

        private void beginLevel() {
            lastKey = lastKey2 = -1;
            deckN = 0;
            oldBand = oldBig = oldSmall = "";
            makeQuestion();
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound()) { finishRound(); return; }
            makeQuestion();
        }

        private boolean sheetType() { return qType >= T_DAYS && qType <= T_FIRSTWD; }

        private int typeFor() {
            if (baby) return level == 0 ? T_TRAIN : level == 1 ? T_YTD : T_NEXT;
            switch (level) {
                case 0: return T_TRAIN;
                case 1: return T_MISSING;
                case 2: return T_YTD;
                case 3: { int r = random.nextInt(100); return r < 45 ? T_NEXT : r < 72 ? T_SEASONM : T_SEASONOF; }
                case 4: return random.nextInt(100) < 60 ? T_DAYS : T_COUNTWD;
                case 5: { int r = random.nextInt(3); return r == 0 ? T_FIND : r == 1 ? T_WEEKDAY : T_FIRSTWD; }
                default: return random.nextInt(100) < 55 ? T_BMONTH : T_BORDER;
            }
        }

        private void makeQuestion() {
            oldBand = band; oldBig = big; oldSmall = small;
            pageT = 0;
            wrongs = 0; phase = ASK; phaseT = 0; qT = 0; shakeT = 9; landed = false; revealN = 0; revealSounded = 0;
            int guard = 0;
            do {
                qType = typeFor();
                setup();
            } while (qType != T_TRAIN && qType != T_MISSING && (keyOf() == lastKey || keyOf() == lastKey2) && ++guard < 30);
            lastKey2 = lastKey; lastKey = keyOf();
            curX = cellX(sel); curY = cellY(sel);
            selSmooth = sel;
        }

        private int keyOf() {
            switch (qType) {
                case T_YTD: return 100 + today * 10 + off + 2;
                case T_NEXT: return 200 + month * 3 + dir;
                case T_SEASONM: return 300 + season;
                case T_SEASONOF: return 400 + month;
                case T_DAYS: return 500 + sy * 13 + sm;
                case T_COUNTWD: return 5000 + sy * 100 + sm * 7 + qWd;
                case T_FIND: return 6000 + qDay;
                case T_WEEKDAY: return 7000 + sm * 40 + qDay;
                case T_FIRSTWD: return 8000 + qWd;
                case T_BMONTH: return 9000 + month * 3 + pet1;
                case T_BORDER: return 10000 + m1 * 100 + m2;
                default: return -5;
            }
        }

        private void row(int n, float cx, float gap, float y, float w, float h) {
            lk = LK_ROW; nSel = n; rowCx = cx; rowGap = gap; rowY = y; curW = w; curH = h;
        }

        private void setup() {
            switch (qType) {
                case T_TRAIN: {
                    slot = qIndex;
                    row(baby ? 2 : 3, 900, 250, 690, 190, 130);
                    ci = CalData.pick(slot, 7, nSel, random, opts);
                    sel = nSel / 2;
                    qText = "下一节是哪个？";
                    band = ""; big = ""; small = "";
                    break;
                }
                case T_MISSING: {
                    if (deckN == 0) { for (int i = 0; i < 7; i++) deck[i] = i; shuffle(deck, 7); deckN = 7; }
                    slot = missing = deck[--deckN];
                    row(3, 900, 250, 690, 190, 130);
                    ci = CalData.pick(missing, 7, 3, random, opts);
                    sel = 1;
                    qText = "缺了哪一节？";
                    band = ""; big = ""; small = "";
                    break;
                }
                case T_YTD: {
                    today = rnd(0, 6);
                    int w = baby ? rnd(1, 2) : rnd(0, 3);
                    off = CalData.DAY_OFF[w]; dayWord = CalData.DAY_WORD[w];
                    ans = ((today + off) % 7 + 7) % 7;
                    if (!baby) { lk = LK_WEEK; nSel = 7; curW = 170; curH = 118; ci = ans; sel = today; }
                    else { row(3, 900, 290, 650, 250, 150); ci = CalData.pick(ans, 7, 3, random, opts); sel = 1; }
                    qText = dayWord + "是星期几？";
                    band = "今天"; big = CalData.WDN[today]; small = "";
                    break;
                }
                case T_NEXT: {
                    month = rnd(1, 12);
                    dir = baby || random.nextInt(100) < 60 ? 1 : -1;
                    ans = ((month - 1 + dir) + 12) % 12 + 1;
                    if (!baby) { lk = LK_MONTHS; nSel = 12; curW = 186; curH = 116; ci = ans - 1; sel = month - 1; }
                    else { row(3, 900, 290, 680, 250, 150); ci = CalData.pick(ans - 1, 12, 3, random, opts); sel = 1; }
                    qText = month + "月" + (dir > 0 ? "的下一个月是？" : "的上一个月是？");
                    band = "月份"; big = month + "月"; small = CalData.MONTH[month - 1];
                    break;
                }
                case T_SEASONM: {
                    season = rnd(0, 3);
                    lk = LK_MONTHS; nSel = 12; curW = 186; curH = 116; sel = rnd(0, 11);
                    qText = "哪个月是" + CalData.SEASON[season] + "？";
                    band = "季节"; big = CalData.SEASON[season]; small = SEMOJI[season];
                    break;
                }
                case T_SEASONOF: {
                    month = rnd(1, 12);
                    row(4, 900, 235, 660, 215, 175);
                    ans = CalData.seasonOf(month); ci = ans; sel = 1;
                    qText = month + "月是什么季节？";
                    band = "月份"; big = month + "月"; small = CalData.MONTH[month - 1];
                    break;
                }
                case T_DAYS: case T_COUNTWD: case T_FIND: case T_WEEKDAY: case T_FIRSTWD: {
                    sy = rnd(2024, 2027); sm = rnd(1, 12);
                    days = CalData.daysIn(sy, sm); firstWd = CalData.firstWd(sy, sm);
                    if (qType == T_DAYS) {
                        int[] pool = {28, 29, 30, 31};
                        int c = 0;
                        if (sm == 2) { opts[c++] = 28; opts[c++] = 29; opts[c++] = random.nextBoolean() ? 30 : 31; }
                        else {
                            opts[c++] = days;
                            while (c < 3) {
                                int v = pool[random.nextInt(4)];
                                boolean dup = false;
                                for (int i = 0; i < c; i++) if (opts[i] == v) dup = true;
                                if (!dup) opts[c++] = v;
                            }
                            java.util.Arrays.sort(opts, 0, 3);
                        }
                        for (int i = 0; i < 3; i++) if (opts[i] == days) ci = i;
                        row(3, SHEET_X, 280, 842, 250, 100);
                        sel = 1;
                        qText = "这个月有几天？";
                    } else if (qType == T_COUNTWD) {
                        qWd = rnd(0, 6);
                        cnt = CalData.countWd(sy, sm, qWd);
                        opts[0] = 3; opts[1] = 4; opts[2] = 5;
                        ci = cnt - 3;
                        row(3, SHEET_X, 280, 842, 250, 100);
                        sel = 1;
                        qText = "有几个星期" + CalData.WD[qWd] + "？";
                    } else if (qType == T_FIND) {
                        qDay = rnd(1, days);
                        lk = LK_DATES; nSel = days; curW = 116; curH = 72;
                        ans = qDay;
                        sel = qDay == 15 ? 9 : 14;
                        qText = "找一找 " + qDay + " 号";
                    } else if (qType == T_WEEKDAY) {
                        qDay = rnd(1, days);
                        lk = LK_HEAD; nSel = 7; curW = 114; curH = 58;
                        ci = CalData.weekdayOf(sy, sm, qDay);
                        sel = 3;
                        qText = sm + "月" + qDay + "日是星期几？";
                    } else {
                        qWd = rnd(0, 6);
                        lk = LK_DATES; nSel = days; curW = 116; curH = 72;
                        ans = CalData.firstOf(sy, sm, qWd);
                        sel = ans == 15 ? 9 : 14;
                        qText = "第一个星期" + CalData.WD[qWd] + "是几号？";
                    }
                    band = sy + "年"; big = sm + "月"; small = "";
                    break;
                }
                case T_BMONTH: {
                    pet1 = rnd(0, 7);
                    month = rnd(1, 12);
                    d1 = rnd(1, CalData.daysIn(2025, month));
                    lk = LK_MONTHS; nSel = 12; curW = 186; curH = 116; ci = month - 1; sel = rnd(0, 11);
                    qText = CalData.PET_NAME[pet1] + "的生日在几月？";
                    band = "生日"; big = month + "月" + d1 + "日"; small = CalData.PET_NAME[pet1];
                    break;
                }
                default: {   // T_BORDER：谁先 / 谁后过生日
                    pet1 = rnd(0, 7);
                    do pet2 = rnd(0, 7); while (pet2 == pet1);
                    do {
                        m1 = rnd(1, 12); d1 = rnd(1, CalData.daysIn(2025, m1));
                        m2 = rnd(1, 12); d2 = rnd(1, CalData.daysIn(2025, m2));
                    } while (Math.abs(m1 - m2) < 2);
                    boolean first = random.nextBoolean();
                    boolean oneEarlier = CalData.dateKey(m1, d1) < CalData.dateKey(m2, d2);
                    ci = first == oneEarlier ? 0 : 1;
                    row(2, 800, 560, 480, 470, 400);
                    sel = random.nextInt(2);
                    qText = first ? "谁先过生日？" : "谁后过生日？";
                    band = "生日"; big = ""; small = "";
                    break;
                }
            }
        }

        private boolean isCorrect(int i) {
            switch (qType) {
                case T_SEASONM: return CalData.seasonOf(i + 1) == season;
                case T_FIND: case T_FIRSTWD: return i + 1 == ans;
                default: return i == ci;
            }
        }

        private int hintIndex() {
            switch (qType) {
                case T_SEASONM: for (int i = 0; i < 12; i++) if (CalData.seasonOf(i + 1) == season) return i; return 0;
                case T_FIND: case T_FIRSTWD: return ans - 1;
                default: return ci;
            }
        }

        // ------------------------------------------------------------ 位置

        private float cellX(int i) {
            switch (lk) {
                case LK_ROW: return rowCx + (i - (nSel - 1) / 2f) * rowGap;
                case LK_WEEK: return 900 + (i - 3) * 176;
                case LK_MONTHS: return 920 + (i % 6 - 2.5f) * 190;
                case LK_DATES: return SHEET_X + ((firstWd + i) % 7 - 3) * 120;
                default: return SHEET_X + (i - 3) * 120;
            }
        }

        private float cellY(int i) {
            switch (lk) {
                case LK_ROW: return rowY;
                case LK_WEEK: return 660;
                case LK_MONTHS: return 618 + (i / 6) * 128;
                case LK_DATES: return 345 + ((firstWd + i) / 7) * 76;
                default: return 275;
            }
        }

        // ------------------------------------------------------------ 操作

        private void celebrate(float x, float y) {
            sound(Sfx.RIGHT);
            happyT = 0;
            squirrel.jump(1);
            if (qType == T_BMONTH) pets[pet1].jump(1);
            ui.fx.burst(x, y, 0xFFFFEB3B, 18);
            ui.fx.burst(x, y, 0xFFFFFFFF, 8, Ui.Fx.DOT);
            ui.fx.text(Math.max(300, Math.min(1300, x)), Math.max(200, y - 80), PRAISE[random.nextInt(PRAISE.length)], 0xFF0277BD, 64);
        }

        private boolean gameKeyDown(int k, int repeat) {
            if (repeat > 0) return true;
            if (phase == RIGHT) {
                if (isOk(k) && phaseT > 0.9f) nextQuestion();
                return true;
            }
            int n = -1;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) n = sel - 1;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) n = sel + 1;
            else if (k == KeyEvent.KEYCODE_DPAD_UP) n = lk == LK_MONTHS ? sel - 6 : lk == LK_DATES ? sel - 7 : -2;
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN) n = lk == LK_MONTHS ? sel + 6 : lk == LK_DATES ? sel + 7 : -2;
            if (n != -1) {
                if (n >= 0 && n < nSel && n != sel) { sel = n; sound(Sfx.MOVE); }
                return true;
            }
            if (isOk(k)) {
                chosen = sel;
                if (isCorrect(sel)) {
                    phase = RIGHT; phaseT = 0; landed = false; revealN = 0; revealSounded = 0;
                    celebrate(cellX(sel), cellY(sel));
                } else {
                    mistakes++; wrongs++; shakeT = 0;
                    sound(Sfx.OOPS); oopsT = 0;
                    squirrel.poke();
                    say(wrongs >= 2 ? "看这里！" : "再想一想～", 2.2f);
                }
            }
            return true;
        }

        private void gameKeyUp(int k) { }

        // ------------------------------------------------------------ 更新

        private float stay() {
            switch (qType) {
                case T_TRAIN: return qIndex == 6 ? 3.4f : 1.5f;
                case T_MISSING: return 1.6f;
                case T_DAYS: return 0.6f + days * 0.045f + 1.1f;
                case T_COUNTWD: return 0.7f + cnt * 0.4f + 1.1f;
                default: return 1.6f;
            }
        }

        private void updateGame(float dt, boolean playing) {
            happyT += dt; oopsT += dt; shakeT += dt; pageT += dt;
            squirrel.pose = happyT < 1.3f ? Toon.HAPPY : oopsT < 0.9f ? Toon.SAD : Toon.IDLE;
            squirrel.update(dt);
            for (Critter p : pets) p.pose = happyT < 1.3f ? Toon.HAPPY : Toon.IDLE;
            for (Critter p : pets) p.update(dt);
            curX = approach(curX, cellX(sel), 18, dt);
            curY = approach(curY, cellY(sel), 18, dt);
            if (!playing) return;
            qT += dt; phaseT += dt;
            if (phase == RIGHT) {
                if (qType == T_TRAIN || qType == T_MISSING) {
                    if (!landed && phaseT >= 0.55f) { landed = true; sound(Sfx.POP); ui.fx.burst(slotX(slot), TRAIN_Y + 40, 0xFFFFFFFF, 6, Ui.Fx.DOT); }
                    if (qType == T_TRAIN && qIndex == 6 && phaseT > 1.1f && revealSounded == 0) { revealSounded = 1; sound(Sfx.WHOOSH); }
                } else if (qType == T_DAYS) {
                    int n = Math.max(0, Math.min(days, (int) ((phaseT - 0.5f) / 0.045f)));
                    while (revealN < n) { revealN++; if (revealN % 3 == 0 && sfx != null && soundOn) sfx.count((revealN / 3 - 1) % 12); }
                } else if (qType == T_COUNTWD) {
                    int n = Math.max(0, Math.min(cnt, (int) ((phaseT - 0.5f) / 0.4f) + 1));
                    if (phaseT < 0.5f) n = 0;
                    while (revealN < n) { if (sfx != null && soundOn) sfx.count(revealN % 12); revealN++; }
                }
                if (phaseT > stay()) nextQuestion();
            }
        }

        // ------------------------------------------------------------ 画面

        private float pulse() { return 0.5f + 0.5f * (float) Math.sin(time * 8); }

        private void drawGame(Canvas c) {
            skyBg(c, 0xFFB3E5FC, 0xFFFFF9C4);
            ui.cloud(c, 420 + 20 * (float) Math.sin(time * 0.3f), 150, 170, 200);
            ui.cloud(c, 1300 - 24 * (float) Math.sin(time * 0.25f), 130, 140, 170);
            // 远山 + 草地
            paint.setColor(0xFFC5E1A5);
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(700 - 40 * (float) Math.sin(x / 260 + 1)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFF9CCC65);
            rect.set(X(-200), Y(800), X(1800), Y(1200));
            c.drawOval(rect, paint);
            if (state == TITLE) return;
            Critter speaker = qType == T_BMONTH ? pets[pet1] : squirrel;
            if (qType != T_BORDER) speaker.draw(c, X(170), Y(805), 320 * s);
            switch (qType) {
                case T_TRAIN: case T_MISSING: drawTrain(c); break;
                case T_YTD: case T_NEXT: case T_SEASONM: case T_SEASONOF: drawPageScene(c); break;
                case T_BMONTH: drawBirthday(c); break;
                case T_BORDER: drawBorder(c); break;
                default: drawSheetScene(c); break;
            }
            drawHint(c);
            drawCursor(c);
            if (phase == ASK || phaseT < 0.2f) {
                float k = easeOutBack(clamp01((qT - 0.5f) / 0.35f));
                if (phase == RIGHT) k *= 1 - easeInCubic(clamp01(phaseT / 0.2f));
                bubble(c, qText, qType == T_BORDER ? 800 : 170, qType == T_BORDER ? 150 : 395, k);
            }
            if (phase == ASK) drawSay(c, 170, qType == T_BORDER ? 270 : 290);
        }

        private void drawHint(Canvas c) {
            if (wrongs < 2 || phase != ASK) return;
            int h = hintIndex();
            ring(c, cellX(h), cellY(h), curW + 16, curH + 16, 0xFFFFEB3B, 10 + 4 * pulse());
        }

        private void drawCursor(Canvas c) {
            if (phase == RIGHT) return;
            ring(c, curX, curY, curW + 12, curH + 12, Toon.OUTLINE, 14 + 3 * pulse());
            ring(c, curX, curY, curW + 12, curH + 12, 0xFFFF7043, 7);
        }

        private void ring(Canvas c, float cx, float cy, float w, float h, int color, float width) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width * s);
            paint.setColor(color);
            rect.set(X(cx - w / 2), Y(cy - h / 2), X(cx + w / 2), Y(cy + h / 2));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private float focus(int i) { return clamp01(1 - (Math.abs(curX - cellX(i)) + Math.abs(curY - cellY(i))) / (lk == LK_DATES || lk == LK_HEAD ? 150 : 260)); }

        private float shake(int i) { return i == chosen ? wobble(shakeT / 0.6f) : 0; }

        // ---------- 火车

        private float slotX(int i) { return 454 + i * 158 + 75; }

        private boolean filled(int i) { return qType == T_TRAIN ? i < qIndex : i != missing; }

        private void drawTrain(Canvas c) {
            float go = 0;
            if (qType == T_TRAIN && qIndex == 6 && phase == RIGHT) go = easeInCubic((phaseT - 1.1f) / 1.3f) * 1800;
            // 铁轨
            paint.setColor(0xFF8D6E63);
            for (int x = 0; x < 1640; x += 44) { rect.set(X(x - go % 44), Y(486), X(x - go % 44 + 24), Y(500)); c.drawRect(rect, paint); }
            paint.setColor(Toon.OUTLINE);
            rect.set(X(0), Y(474), X(W), Y(486));
            c.drawRect(rect, paint);
            paint.setColor(0xFFB0BEC5);
            rect.set(X(0), Y(474), X(W), Y(480));
            c.drawRect(rect, paint);
            drawEngine(c, go);
            for (int i = 0; i < 7; i++) {
                float x = slotX(i) + go;
                boolean fl = phase == RIGHT && i == slot;
                if (filled(i) && !fl) {
                    float k = qType == T_MISSING ? easeOutBack(clamp01((qT - i * 0.06f) / 0.35f)) : 1;
                    if (qType == T_TRAIN && i == qIndex - 1) k = 1;
                    drawCarriage(c, x, TRAIN_Y, i, k, 0);
                } else if (!fl) {
                    // 空位：虚线框
                    boolean isTarget = i == slot;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5 * s);
                    paint.setPathEffect(dash);
                    paint.setColor(isTarget ? Color.argb((int) (150 + 100 * pulse()), 255, 112, 67) : Color.argb(120, 120, 144, 156));
                    rect.set(X(x - 72), Y(TRAIN_Y - 50), X(x + 72), Y(TRAIN_Y + 42));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    paint.setPathEffect(null);
                    paint.setStyle(Paint.Style.FILL);
                    ui.center(c, NUM[i + 1], x, TRAIN_Y + 18, 56, Color.argb(isTarget ? 180 : 90, 80, 100, 110));
                }
            }
            // 选项（侧线上的车厢）
            paint.setColor(0xFF8D6E63);
            rect.set(X(rowCx - nSel * 125 - 40), Y(750), X(rowCx + nSel * 125 + 40), Y(762));
            c.drawRect(rect, paint);
            for (int i = 0; i < nSel; i++) {
                float cx = cellX(i), cy = rowY;
                int wd = opts[i];
                if (phase == RIGHT && i == chosen) {
                    float m = easeInOutCubic(phaseT / 0.55f);
                    float x = lerp(cx, slotX(slot) + go, m), y = lerp(cy, TRAIN_Y, m);
                    float bump = landed ? 1 + 0.1f * (float) Math.sin(Math.PI * clamp01((phaseT - 0.55f) / 0.4f)) : 1;
                    drawCarriage(c, x, y, wd, bump, 0);
                } else if (phase != RIGHT || i != chosen) {
                    float f = focus(i);
                    drawCarriage(c, cx, cy, wd, (1 + 0.14f * easeOutBack(f)) * easeOutBack(clamp01((qT - 0.1f - i * 0.08f) / 0.35f)), shake(i) * 9);
                }
            }
        }

        private void drawCarriage(Canvas c, float cx, float cy, int wd, float k, float rot) {
            if (k <= 0.01f) return;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            if (rot != 0) c.rotate(rot, X(cx), Y(cy));
            // 轮子和挂钩
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(cx - 42), Y(cy + 46), 20 * s, paint);
            c.drawCircle(X(cx + 42), Y(cy + 46), 20 * s, paint);
            rect.set(X(cx - 82), Y(cy + 24), X(cx - 60), Y(cy + 34));
            c.drawRect(rect, paint);
            paint.setColor(0xFF78909C);
            c.drawCircle(X(cx - 42), Y(cy + 46), 14 * s, paint);
            c.drawCircle(X(cx + 42), Y(cy + 46), 14 * s, paint);
            int col = WCOL[wd];
            blob(c, cx - 75, cy - 52, cx + 75, cy + 42, 16, col);
            paint.setColor(Toon.dark(col, 0.78f));
            rect.set(X(cx - 70), Y(cy - 50), X(cx + 70), Y(cy - 40));
            c.drawRect(rect, paint);
            paint.setColor(0xFFE1F5FE);
            for (int i = 0; i < 2; i++) {
                float wx = cx - 52 + i * 62;
                rect.set(X(wx), Y(cy - 34), X(wx + 42), Y(cy - 10));
                c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            }
            ui.label(c, CalData.WDN[wd], cx, cy + 32, 34, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            c.restore();
        }

        private void drawEngine(Canvas c, float go) {
            float x0 = 280 + go;
            // 烟
            for (int j = 0; j < 3; j++) {
                float t = (time * 0.55f + j / 3f) % 1f;
                paint.setColor(Color.argb((int) (190 * (1 - t)), 255, 255, 255));
                c.drawCircle(X(x0 + 50 + t * 70), Y(318 - t * 100), (14 + t * 22) * s, paint);
            }
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(x0 + 40), Y(TRAIN_Y + 48), 24 * s, paint);
            c.drawCircle(X(x0 + 110), Y(TRAIN_Y + 48), 24 * s, paint);
            c.drawCircle(X(x0 + 150), Y(TRAIN_Y + 48), 18 * s, paint);
            paint.setColor(0xFF78909C);
            c.drawCircle(X(x0 + 40), Y(TRAIN_Y + 48), 17 * s, paint);
            c.drawCircle(X(x0 + 110), Y(TRAIN_Y + 48), 17 * s, paint);
            blob(c, x0 + 30, TRAIN_Y - 100, x0 + 62, TRAIN_Y - 40, 8, 0xFF5D4037);       // 烟囱
            blob(c, x0 + 6, TRAIN_Y - 54, x0 + 118, TRAIN_Y + 40, 26, 0xFFEF5350);          // 车头
            blob(c, x0 + 100, TRAIN_Y - 84, x0 + 172, TRAIN_Y + 40, 14, 0xFFD84343);       // 驾驶室
            paint.setColor(0xFFE1F5FE);
            rect.set(X(x0 + 114), Y(TRAIN_Y - 64), X(x0 + 158), Y(TRAIN_Y - 28));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(0xFFFFEB3B);
            c.drawCircle(X(x0 + 14), Y(TRAIN_Y - 8), 11 * s, paint);
        }

        // ---------- 撕日历的页

        private void drawPageScene(Canvas c) {
            float ek = easeOutBack(clamp01(pageT / 0.5f));
            float drop = (1 - easeOutCubic(clamp01(pageT / 0.5f))) * -90;
            drawPage(c, 900, 330 + drop, band, big, small, ek, 0, 1);
            if (pageT < 0.7f && oldBig.length() > 0) {   // 上一页被撕下来飞走
                float u = easeInCubic(pageT / 0.7f);
                drawPage(c, 900 - 700 * u, 330 + 520 * u, oldBand, oldBig, oldSmall, 1, -30 * u, 1 - u);
            }
            if (qType == T_YTD && !baby) {
                for (int i = 0; i < 7; i++) drawWdTile(c, cellX(i), cellY(i), 164, 108, i, focus(i), shake(i));
                // 今天的小旗子
                float bob = 6 * (float) Math.sin(time * 5);
                ui.center(c, "▼", cellX(today), cellY(today) - 70 + bob, 40, 0xFFEF5350);
                ui.center(c, "今天", cellX(today), cellY(today) - 100 + bob, 32, 0xFFEF5350);
            } else if (lk == LK_ROW && qType == T_YTD) {
                for (int i = 0; i < nSel; i++) drawWdTile(c, cellX(i), cellY(i), 230, 130, opts[i], focus(i), shake(i));
            } else if (lk == LK_MONTHS) {
                for (int i = 0; i < 12; i++) drawMonthTile(c, cellX(i), cellY(i), i, 176, 108, focus(i), shake(i));
            } else if (qType == T_NEXT) {
                for (int i = 0; i < nSel; i++) drawMonthTile(c, cellX(i), cellY(i), opts[i], 230, 130, focus(i), shake(i));
            } else if (qType == T_SEASONOF) {
                for (int i = 0; i < 4; i++) drawSeasonTile(c, cellX(i), cellY(i), i, focus(i), shake(i));
            }
        }

        private void drawPage(Canvas c, float cx, float cy, String bnd, String bg, String sm2, float k, float rot, float alpha) {
            if (k <= 0.01f || alpha <= 0.01f || bg.length() == 0) return;
            if (alpha < 1) {
                rect.set(0, 0, getWidth(), getHeight());
                c.saveLayerAlpha(rect, (int) (255 * alpha));
            } else c.save();
            c.rotate(rot, X(cx), Y(cy));
            c.scale(k, k, X(cx), Y(cy));
            ui.panel(c, cx - 200, cy - 165, cx + 200, cy + 165, 30, Color.WHITE);
            paint.setColor(0xFFEF5350);
            rect.set(X(cx - 200), Y(cy - 165), X(cx + 200), Y(cy - 85));
            c.save();
            c.clipRect(rect);
            rect.set(X(cx - 200), Y(cy - 165), X(cx + 200), Y(cy + 40));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            c.restore();
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(X(cx - 90), Y(cy - 150), 9 * s, paint);
            c.drawCircle(X(cx + 90), Y(cy - 150), 9 * s, paint);
            ui.label(c, bnd, cx, cy - 106, 46, Color.WHITE, 0xFFB71C1C, Paint.Align.CENTER);
            float size = 190;
            text.setTextSize(size * s);
            float w = text.measureText(bg) / s;
            if (w > 350) size *= 350 / w;
            ui.label(c, bg, cx, cy + 36 + (size < 100 ? 8 : 0), size, 0xFF3B2A2F, 0, Paint.Align.CENTER);
            if (sm2.length() > 0) ui.label(c, sm2, cx, cy + 128, 46, 0xFF8D6E63, 0, Paint.Align.CENTER);
            c.restore();
        }

        private void drawWdTile(Canvas c, float cx, float cy, float w, float h, int wd, float f, float shk) {
            c.save();
            float k = 1 + 0.1f * easeOutBack(f);
            c.scale(k, k, X(cx), Y(cy));
            if (shk != 0) c.rotate(shk * 8, X(cx), Y(cy));
            blob(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, 26, WCOL[wd]);
            ui.label(c, CalData.WDN[wd], cx, cy + h * 0.17f, Math.min(46, w * 0.27f), Color.WHITE, Toon.dark(WCOL[wd], 0.55f), Paint.Align.CENTER);
            c.restore();
        }

        private void drawMonthTile(Canvas c, float cx, float cy, int m, float w, float h, float f, float shk) {
            c.save();
            float k = 1 + 0.1f * easeOutBack(f);
            c.scale(k, k, X(cx), Y(cy));
            if (shk != 0) c.rotate(shk * 8, X(cx), Y(cy));
            int col = SCOL[CalData.seasonOf(m + 1)];
            blob(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, 26, col);
            ui.label(c, NUM[m + 1] + "月", cx, cy + 6, h * 0.46f, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            ui.center(c, CalData.MONTH[m], cx, cy + h * 0.36f, h * 0.22f, Toon.dark(col, 0.5f));
            c.restore();
        }

        private void drawSeasonTile(Canvas c, float cx, float cy, int se, float f, float shk) {
            c.save();
            float k = 1 + 0.1f * easeOutBack(f);
            c.scale(k, k, X(cx), Y(cy));
            if (shk != 0) c.rotate(shk * 8, X(cx), Y(cy));
            blob(c, cx - 108, cy - 88, cx + 108, cy + 88, 30, SCOL[se]);
            text.setTextSize(78 * s);
            text.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(SEMOJI[se], X(cx), Y(cy - 4), text);
            ui.label(c, CalData.SEASON[se], cx, cy + 60, 42, Color.WHITE, Toon.dark(SCOL[se], 0.55f), Paint.Align.CENTER);
            c.restore();
        }

        // ---------- 月历

        private void drawSheetScene(Canvas c) {
            float k = easeOutBack(clamp01(qT / 0.45f));
            c.save();
            c.scale(k, k, X(SHEET_X), Y(450));
            ui.panel(c, 520, 108, 1480, 786, 36, Color.WHITE);
            paint.setColor(0xFFEF5350);
            rect.set(X(520), Y(108), X(1480), Y(196));
            c.save(); c.clipRect(rect);
            rect.set(X(520), Y(108), X(1480), Y(260));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            c.restore();
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(X(700), Y(128), 11 * s, paint);
            c.drawCircle(X(1300), Y(128), 11 * s, paint);
            ui.label(c, sy + "年 " + sm + "月", SHEET_X, 178, 66, Color.WHITE, 0xFFB71C1C, Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) {
                float hx = SHEET_X + (i - 3) * 120;
                paint.setColor(i >= 5 ? 0xFFFFCDD2 : 0xFFE3F2FD);
                rect.set(X(hx - 54), Y(246), X(hx + 54), Y(302));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                ui.center(c, CalData.WD[i], hx, 286, 40, i >= 5 ? 0xFFD32F2F : 0xFF1565C0);
            }
            for (int d = 1; d <= days; d++) {
                int idx = firstWd + d - 1;
                float x = SHEET_X + (idx % 7 - 3) * 120, y = 345 + (idx / 7) * 76;
                int col = idx % 7 >= 5 ? 0xFFFFEBEE : 0xFFF5F9FF;
                float dk = 1;
                boolean rev = false;
                if (phase == RIGHT) {
                    if (qType == T_DAYS) rev = d <= revealN;
                    else if (qType == T_COUNTWD) rev = idx % 7 == qWd && cntBefore(d) < revealN;
                    else if ((qType == T_FIND || qType == T_FIRSTWD) && d == ans) { rev = true; dk = 1 + 0.18f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.5f)); }
                    else if (qType == T_WEEKDAY && idx % 7 == ci) rev = true;
                }
                if (qType == T_WEEKDAY && d == qDay) col = phase == RIGHT ? 0xFFFFF176 : Color.rgb(255, 235, (int) (90 + 100 * pulse()));
                if (rev) col = 0xFFAED581;
                if (dk != 1) { c.save(); c.scale(dk, dk, X(x), Y(y)); }
                paint.setColor(col);
                rect.set(X(x - 54), Y(y - 33), X(x + 54), Y(y + 33));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                text.setTextSize(38 * s);
                text.setColor(idx % 7 >= 5 ? 0xFFD32F2F : 0xFF37474F);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(NUM[d], X(x), Y(y + 13), text);
                if (dk != 1) c.restore();
            }
            c.restore();
            if (lk == LK_ROW) {
                for (int i = 0; i < 3; i++) {
                    float f = focus(i);
                    if (phase == RIGHT && i != chosen) f = 0;
                    float sh = shake(i) * 14;
                    ui.button(c, cellX(i) + sh, cellY(i), 240, 92, opts[i] + (qType == T_DAYS ? " 天" : " 个"), BTN_COL[i], f);
                }
            }
        }

        private int cntBefore(int d) {   // d 号之前（含）有几个和 qWd 同星期的日子，用来按顺序点亮
            int n = 0;
            for (int x = 1; x <= d; x++) if ((firstWd + x - 1) % 7 == qWd) n++;
            return n - 1;
        }

        // ---------- 生日

        private void drawBirthday(Canvas c) {
            float ek = easeOutBack(clamp01(pageT / 0.5f));
            drawPage(c, 900, 330 + (1 - easeOutCubic(clamp01(pageT / 0.5f))) * -90, band, big, small, ek, 0, 1);
            if (pageT < 0.7f && oldBig.length() > 0) {
                float u = easeInCubic(pageT / 0.7f);
                drawPage(c, 900 - 700 * u, 330 + 520 * u, oldBand, oldBig, oldSmall, 1, -30 * u, 1 - u);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            float bob = 8 * (float) Math.sin(time * 3);
            text.setTextSize(150 * s);
            c.drawText("🎂", X(1210), Y(420 + bob * 0.5f), text);
            text.setTextSize(90 * s);
            c.drawText("🎈", X(330), Y(300 + bob), text);
            c.drawText("🎈", X(1380), Y(250 - bob), text);
            for (int i = 0; i < 12; i++) drawMonthTile(c, cellX(i), cellY(i), i, 176, 108, focus(i), shake(i));
        }

        private void drawBorder(Canvas c) {
            for (int i = 0; i < 2; i++) {
                float cx = cellX(i);
                float f = focus(i);
                if (phase == RIGHT && i != chosen) f = 0;
                int p = i == 0 ? pet1 : pet2;
                int mm = i == 0 ? m1 : m2, dd = i == 0 ? d1 : d2;
                c.save();
                float k = 1 + 0.05f * easeOutBack(f);
                c.scale(k, k, X(cx), Y(480));
                if (shake(i) != 0) c.rotate(shake(i) * 4, X(cx), Y(480));
                blob(c, cx - 230, 290, cx + 230, 676, 40, i == 0 ? 0xFFFFF3E0 : 0xFFE8F5E9);
                pets[p].draw(c, X(cx), Y(520), 230 * s);
                ui.title(c, mm + "月" + dd + "日", cx, 626, 66, 0xFFEF5350);
                ui.center(c, CalData.PET_NAME[p], cx, 345, 40, 0xFF8D6E63);
                c.restore();
            }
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
            c.drawText(str, X(bx) + ui.inkDx(text, str), Y(by + 14), text);   // 按墨迹居中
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
