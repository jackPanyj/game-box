package com.jack.tvpiano;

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
 * 小小钢琴：遥控器弹两个八度（C4~C6）的彩色小钢琴。
 * 三种玩法：自由弹；跟着弹（下一个要按的键会发光、音符会跳，按对了才往下走，不催也不扣分）；听一听（钢琴自己弹一遍）。
 * ◀ ▶ 选琴键，▲ ▼ 在黑键 / 白键之间切换，OK 弹；有数字键的话 1~7 直接弹 do~si，8 是高音 do。
 * 返回 / B / Start 打开菜单，菜单里再按返回退出。
 */
public class PianoActivity extends Activity {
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
        // 琴键几何（虚拟坐标 1600×900）
        private static final float KX0 = 80, KW = 96, KY = 470, KH = 350, BW = 60, BH = 222;
        private static final float CASE_L = 46, CASE_T = 424, CASE_R = 1554, CASE_B = 842;
        // 上方落音符的区域
        private static final float LANE_TOP = 120, LANE_BOT = 416, PX_BEAT = 78;
        // 菜单卡片（放在上半屏，琴键一直露在下面）
        private static final float CARD_L = 250, CARD_T = 92, CARD_R = 1350, CARD_B = 420, CARD_CX = 800;
        private static final int WHITES = 15, BLACKS = 10, SEMIS = 25;
        private static final int TITLE = 0, SONGS = 1, PLAY = 2, PAUSE = 3, DONE = 4;
        private static final int FREE = 0, LEARN = 1, LISTEN = 2;
        private static final int[] WHITE_OFF = {0, 2, 4, 5, 7, 9, 11};
        private static final int[] BLACK_AFTER = {0, 1, 3, 4, 5};   // 黑键在一个八度里第几个白键的右边
        private static final String[] SOLFA = {"do", "re", "mi", "fa", "sol", "la", "si"};
        private static final String[] ANIMALS = {"🐱", "🐶", "🐰", "🐻", "🐼", "🐸", "🐥", "🐵", "🐷", "🦊", "🐯", "🐨", "🐧", "🦁", "🐳"};
        private static final int[] PASTEL = {
                0xFFFFCDD2, 0xFFFFE0B2, 0xFFFFF9C4, 0xFFDCEDC8, 0xFFB2EBF2, 0xFFBBDEFB, 0xFFD1C4E9,
                0xFFF8BBD0, 0xFFFFECB3, 0xFFF0F4C3, 0xFFC8E6C9, 0xFFB2DFDB, 0xFFC5CAE9, 0xFFE1BEE7, 0xFFFFCCBC};
        private static final int[] VIVID = {
                0xFFE57373, 0xFFFFA726, 0xFFFBC02D, 0xFF9CCC65, 0xFF26C6DA, 0xFF42A5F5, 0xFF9575CD,
                0xFFF06292, 0xFFFFB300, 0xFFC0CA33, 0xFF66BB6A, 0xFF26A69A, 0xFF5C6BC0, 0xFFAB47BC, 0xFFFF7043};
        private static final String[] GLYPHS = {"♪", "♫"};
        private static final String[] MODE_NAMES = {"自由弹", "跟着弹", "听一听"};
        private static final String[] MODE_ICONS = {"🎹", "🌟", "👂"};
        private static final String[] MODE_DESC = {"想弹什么弹什么", "按发光的琴键", "钢琴先弹给你听"};
        private static final String[] PRAISE = {"真棒！", "好听！", "继续加油！", "太厉害了！", "弹得真好！"};
        private static final String[] PAUSE_FREE = {"继续弹", "换个玩法"};
        private static final String[] PAUSE_LEARN = {"继续", "从头开始", "换一首", "换个玩法"};
        private static final String[] PAUSE_LISTEN = {"继续听", "从头听", "换一首", "换个玩法"};
        private static final String[] DONE_LEARN = {"再弹一次", "听一听", "换一首"};
        private static final String[] DONE_LISTEN = {"跟着弹", "再听一遍", "换一首"};
        private static final int PURPLE = 0xFF6A3FB5, INK = 0xFF4A3470, GOLD = 0xFFFFB300;

        static final class Note { float x, y, dx, rise, age, life, size, rot, phase; String g; int color; }   // 飘起来的 ♪ ♫
        static final class Spark { float x, y, vx, vy, age, life, size; int color; boolean star; }
        static final class Ripple { float x, age, life; int color; boolean black; }                           // 琴键根部的一圈光
        static final class Pop { float x, y, age, life, size; String s; int color; }                          // 飘字
        static final class Confetti { float x, y, vx, vy, rot, vr, age, life, w, h, sway; int color; }
        static final class Pending { float t; int semi; }                                                    // 定时要弹的音（庆祝的小琶音）

        private final ArrayList<Note> notes = new ArrayList<>();
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final ArrayList<Ripple> ripples = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Confetti> confetti = new ArrayList<>();
        private final ArrayList<Pending> pending = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Path railPath = new Path();
        private Piano piano = new Piano();
        private Sfx sfx = new Sfx();
        private boolean hidden, frameScheduled, wasReady, guide;
        private long lastFrame;

        // 每个半音（0 = C4 … 24 = C6）对应的琴键
        private final boolean[] semiBlack = new boolean[SEMIS];
        private final float[] semiX = new float[SEMIS];
        private final int[] semiColor = new int[SEMIS];    // 颜色序号（黑键用左边白键的颜色）
        private final String[] semiName = new String[SEMIS];
        private final int[] whiteSemi = new int[WHITES], blackSemi = new int[BLACKS], blackLeft = new int[BLACKS];
        private final float[] pressT = new float[SEMIS];
        private final LinearGradient[] keyShader = new LinearGradient[WHITES];
        private final LinearGradient blackShader, caseShader;
        private Shader bg;
        private int bgH = -1;

        private int state = TITLE, mode = FREE, titleSel, songSel, menuSel, song, idx, played, doneCount, starsShown;
        private int row, selW, selB, lastWhite, lastNote = -1, prevNote = -1;
        private float selX, rowE, selPulse, scroll, scrollTarget, listenT, glideDelay = -1, finishDelay = -1;
        private float time, cardT, doneT, hintT = 9, hudPulse, lastNoteT = 9, prevNoteT = 9, wiggleT = 9, readyT;
        private final float[] hl = new float[8];
        private final boolean[] done = new boolean[Songs.count()];   // 哪些歌已经学会了   // 卡片里每个选项的高亮程度（缓动）
        private String hudLeft = "";

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("piano", Context.MODE_PRIVATE);
            guide = prefs.getBoolean("guide", true);
            countDone();
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，进度变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < WHITES; i++) {
                int sm = 12 * (i / 7) + WHITE_OFF[i % 7];
                whiteSemi[i] = sm;
                semiX[sm] = KX0 + (i + 0.5f) * KW;
                semiColor[sm] = i;
                semiName[sm] = SOLFA[i % 7];
                keyShader[i] = new LinearGradient(0, 0, 0, KH, mix(PASTEL[i], Color.WHITE, 0.65f), PASTEL[i], Shader.TileMode.CLAMP);
            }
            for (int b = 0; b < BLACKS; b++) {
                int left = 7 * (b / 5) + BLACK_AFTER[b % 5];
                int sm = whiteSemi[left] + 1;
                blackLeft[b] = left;
                blackSemi[b] = sm;
                semiBlack[sm] = true;
                semiX[sm] = KX0 + (left + 1) * KW;
                semiColor[sm] = left;
                semiName[sm] = SOLFA[left % 7] + "♯";
            }
            for (int i = 0; i < SEMIS; i++) pressT[i] = 9;
            blackShader = new LinearGradient(0, 0, 0, BH, Color.rgb(94, 78, 120), Color.rgb(40, 31, 54), Shader.TileMode.CLAMP);
            caseShader = new LinearGradient(0, CASE_T, 0, CASE_B, Color.rgb(179, 157, 219), Color.rgb(126, 87, 194), Shader.TileMode.CLAMP);
            rect.set(CASE_L, CASE_T, CASE_R, KY);
            railPath.addRoundRect(rect, new float[]{34, 34, 34, 34, 0, 0, 0, 0}, Path.Direction.CW);
            selX = semiX[0];
            setFocusable(true);
        }

        private void countDone() {
            doneCount = 0;
            for (int i = 0; i < Songs.count(); i++) { done[i] = prefs.getBoolean("done_" + i, false); if (done[i]) doneCount++; }
        }

        // ------------------------------------------------------------ 流程

        private void toTitle() { state = TITLE; cardT = 0; resetHl(); }

        private void toSongs(int m) { mode = m; state = SONGS; cardT = 0; songSel = song; resetHl(); }

        private void startFree() {
            mode = FREE; state = PLAY; cardT = 0;
            lastNote = -1; prevNote = -1; hintT = 0;
            hudLeft = MODE_ICONS[FREE] + " " + MODE_NAMES[FREE];
        }

        private void startSong(int m, int sg) {
            mode = m; song = sg; idx = 0; state = PLAY; cardT = 0; hintT = 0;
            scroll = -4; scrollTarget = 0;   // 音符从上面缓缓落下来
            glideDelay = -1; finishDelay = -1; listenT = -1.0f;
            confetti.clear(); pending.clear();
            hudLeft = MODE_ICONS[m] + " " + MODE_NAMES[m] + " · " + Songs.NAMES[sg];
            if (m == LEARN && guide) selectSemi(Songs.NOTE[sg][0]);
        }

        private void resume() { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); }

        /** 一首歌弹完 / 听完。 */
        private void finishSong() {
            state = DONE; doneT = 0; cardT = -0.6f; menuSel = 0; starsShown = 0; resetHl();
            if (mode == LEARN) {
                prefs.edit().putBoolean("done_" + song, true).apply();
                countDone();
                confettiBurst(110);
            } else confettiBurst(40);
            // 小琶音：do mi sol 高音do
            int[] arp = {12, 16, 19, 24};
            for (int i = 0; i < arp.length; i++) { Pending p = new Pending(); p.t = 0.1f + i * 0.13f; p.semi = arp[i]; pending.add(p); }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; resetHl(); }
            if (piano != null) piano.stopAll();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (sfx != null) sfx.play(id); }

        private boolean ready() { return piano != null && piano.isReady(); }

        private int songLen() { return Songs.NOTE[song].length; }

        private void resetHl() { for (int i = 0; i < hl.length; i++) hl[i] = 0; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            switch (state) {
                case PLAY:
                    state = PAUSE; cardT = 0; menuSel = 0; resetHl();
                    sound(Sfx.CLICK);
                    return false;
                case SONGS: toTitle(); sound(Sfx.CLICK); return false;
                case DONE: toSongs(mode); sound(Sfx.CLICK); return false;
                default: return true;   // 首页、菜单里再按返回：退出
            }
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static boolean isDir(int k) { return k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT; }

        /** 数字键 1~8 → 白键 0~7（do re mi fa sol la si 高音do），其他返回 -1。 */
        private static int numKey(int k) {
            if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_8) return k - KeyEvent.KEYCODE_1;
            if (k >= KeyEvent.KEYCODE_NUMPAD_1 && k <= KeyEvent.KEYCODE_NUMPAD_8) return k - KeyEvent.KEYCODE_NUMPAD_1;
            return -1;
        }

        boolean keyDown(int k, int repeat) {
            int num = numKey(k);
            if (state == PLAY) {
                // 长按 OK 产生的重复事件不算，否则会像机关枪一样连响；想连弹就一下一下按
                if (isOk(k)) { if (repeat == 0) userPlay(selSemi()); return true; }
                if (num >= 0) {
                    if (repeat == 0) { selectSemi(whiteSemi[num]); userPlay(whiteSemi[num]); }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: move(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: move(1); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: if (repeat == 0) toBlack(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (repeat == 0) toWhite(); return true;
                }
                return false;
            }
            if (repeat > 0) return isOk(k) || isDir(k) || num >= 0;
            if (num >= 0) {   // 菜单界面琴键也露着，数字键照样能弹
                if (ready()) { selectSemi(whiteSemi[num]); userPlay(whiteSemi[num]); }
                return true;
            }
            switch (state) {
                case TITLE:
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int n = clamp(titleSel + (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1), 0, 2);
                        if (n != titleSel) { titleSel = n; sound(Sfx.MOVE); }
                        return true;
                    }
                    if (isOk(k)) {
                        if (!ready()) { pop(CARD_CX, CARD_T + 40, "马上就好～", PURPLE, 40); return true; }
                        sound(Sfx.CLICK);
                        if (titleSel == FREE) startFree(); else toSongs(titleSel);
                        return true;
                    }
                    return isDir(k);
                case SONGS:
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int n = clamp(songSel + (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1), 0, Songs.count() - 1);
                        if (n != songSel) { songSel = n; sound(Sfx.MOVE); }
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (mode == LEARN) { guide = !guide; prefs.edit().putBoolean("guide", guide).apply(); sound(Sfx.CLICK); }
                        return true;
                    }
                    if (isOk(k)) { sound(Sfx.CLICK); startSong(mode, songSel); return true; }
                    return false;
                case PAUSE:
                case DONE:
                    String[] items = menuItems();
                    if (isDir(k)) {
                        int d = (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_UP) ? -1 : 1;
                        int n = clamp(menuSel + d, 0, items.length - 1);
                        if (n != menuSel) { menuSel = n; sound(Sfx.MOVE); }
                        return true;
                    }
                    if (isOk(k)) {
                        if (state == DONE && doneT < 1.1f) return true;   // 刚弹完时小手可能还在狂按 OK，先别误选
                        menuAction(menuSel);
                        return true;
                    }
                    return false;
            }
            return false;
        }

        private String[] menuItems() {
            if (state == DONE) return mode == LEARN ? DONE_LEARN : DONE_LISTEN;
            return mode == FREE ? PAUSE_FREE : mode == LEARN ? PAUSE_LEARN : PAUSE_LISTEN;
        }

        private void menuAction(int i) {
            sound(Sfx.CLICK);
            if (state == PAUSE) {
                if (i == 0) resume();
                else if (mode == FREE || i == 3) toTitle();
                else if (i == 1) startSong(mode, song);
                else toSongs(mode);
            } else {   // DONE
                if (i == 0) startSong(LEARN, song);
                else if (i == 1) startSong(LISTEN, song);
                else toSongs(mode);
            }
        }

        private int selSemi() { return row == 0 ? whiteSemi[selW] : blackSemi[selB]; }

        private float selTargetX() { return semiX[selSemi()]; }

        private void selectSemi(int semi) {
            int before = selSemi(), r0 = row;
            if (semiBlack[semi]) {
                row = 1;
                for (int b = 0; b < BLACKS; b++) if (blackSemi[b] == semi) selB = b;
            } else {
                row = 0;
                for (int i = 0; i < WHITES; i++) if (whiteSemi[i] == semi) { selW = i; lastWhite = i; }
            }
            if (selSemi() != before || row != r0) selPulse = 1;
        }

        private void move(int d) {
            int before = selSemi();
            if (row == 0) { selW = clamp(selW + d, 0, WHITES - 1); lastWhite = selW; }
            else selB = clamp(selB + d, 0, BLACKS - 1);
            if (selSemi() != before) { selPulse = 1; sound(Sfx.MOVE); glideDelay = -1; }
        }

        /** ▲：跳到旁边最近的黑键（优先右边那个）。 */
        private void toBlack() {
            if (row == 1) return;
            float x = semiX[whiteSemi[selW]] + 10;
            int best = 0;
            for (int b = 1; b < BLACKS; b++) if (Math.abs(semiX[blackSemi[b]] - x) < Math.abs(semiX[blackSemi[best]] - x)) best = b;
            selB = best; row = 1; selPulse = 1; glideDelay = -1;
            sound(Sfx.MOVE);
        }

        /** ▼：回到白键（如果刚才那个白键就在旁边就回到它，否则回到左边的白键）。 */
        private void toWhite() {
            if (row == 0) return;
            float x = semiX[blackSemi[selB]];
            selW = Math.abs(semiX[whiteSemi[lastWhite]] - x) < KW ? lastWhite : blackLeft[selB];
            lastWhite = selW; row = 0; selPulse = 1; glideDelay = -1;
            sound(Sfx.MOVE);
        }

        /** 小朋友按下一个琴键。 */
        private void userPlay(int semi) {
            if (!ready()) { pop(800, 300, "钢琴准备中…", PURPLE, 44); return; }
            hit(semi, 0.85f);
            played++;
            if (mode == FREE && state == PLAY) hudPulse = 1;
            if (state == PLAY && mode == LEARN && idx < songLen() && finishDelay < 0) {
                if (semi == Songs.NOTE[song][idx]) correct(semi);
                else wiggleT = 0;   // 按错了：不扣分，只让该按的音符轻轻摇一摇提醒一下
            }
        }

        private void correct(int semi) {
            float x = semiX[semi];
            sparkle(x, KY - 20, VIVID[semiColor[semi]], 12);
            idx++;
            hudPulse = 1;
            scrollTarget = idx < songLen() ? Songs.START[song][idx] : Songs.TOTAL[song];
            if (idx % 8 == 0 && idx < songLen()) {
                pop(800, 200, PRAISE[random.nextInt(PRAISE.length)], VIVID[random.nextInt(VIVID.length)], 56);
                sound(Sfx.TING);
            }
            if (idx >= songLen()) finishDelay = 0.7f;
            else if (guide) glideDelay = 0.28f;   // 稍等一下再把选框滑到下一个键
        }

        /** 琴键发声 + 动画 + 飘音符。 */
        private void hit(int semi, float vol) {
            if (piano != null) piano.play(semi, vol);
            pressT[semi] = 0;
            int col = VIVID[semiColor[semi]];
            float x = semiX[semi];
            int n = 1 + random.nextInt(2);
            for (int i = 0; i < n && notes.size() < 60; i++) {
                Note p = new Note();
                p.x = x + (random.nextFloat() - 0.5f) * 30; p.y = KY - 14;
                p.dx = (random.nextFloat() - 0.5f) * 150; p.rise = 170 + random.nextFloat() * 150;
                p.life = 1.1f + random.nextFloat() * 0.5f; p.size = 42 + random.nextFloat() * 22;
                p.rot = (random.nextFloat() - 0.5f) * 40; p.phase = random.nextFloat() * 6.28f;
                p.g = GLYPHS[random.nextInt(GLYPHS.length)]; p.color = col;
                notes.add(p);
            }
            if (ripples.size() < 20) {
                Ripple r = new Ripple(); r.x = x; r.life = 0.6f; r.color = col; r.black = semiBlack[semi]; ripples.add(r);
            }
            prevNote = lastNote; prevNoteT = lastNoteT; lastNote = semi; lastNoteT = 0;
        }

        private void sparkle(float x, float y, int color, int n) {
            for (int i = 0; i < n && sparks.size() < 200; i++) {
                Spark b = new Spark();
                double a = -Math.PI * (0.1 + 0.8 * random.nextFloat());
                float sp = 300 + random.nextFloat() * 500;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.life = 0.6f + random.nextFloat() * 0.4f; b.size = 22 + random.nextFloat() * 18;
                b.color = i % 3 == 0 ? GOLD : color; b.star = i % 2 == 0;
                sparks.add(b);
            }
        }

        private void confettiBurst(int n) {
            for (int i = 0; i < n && confetti.size() < 220; i++) {
                Confetti f = new Confetti();
                if (i % 2 == 0) {   // 一半从横幅中间炸开
                    double a = random.nextFloat() * Math.PI * 2;
                    float sp = 350 + random.nextFloat() * 650;
                    f.x = CARD_CX; f.y = 190; f.vx = (float) Math.cos(a) * sp; f.vy = (float) Math.sin(a) * sp - 200;
                } else {             // 一半从屏幕上方飘下来
                    f.x = random.nextFloat() * W; f.y = -20 - random.nextFloat() * 300;
                    f.vx = (random.nextFloat() - 0.5f) * 120; f.vy = 100 + random.nextFloat() * 150;
                }
                f.rot = random.nextFloat() * 360; f.vr = (random.nextFloat() - 0.5f) * 500;
                f.life = 2.6f + random.nextFloat() * 1.4f; f.w = 14 + random.nextFloat() * 10; f.h = 8 + random.nextFloat() * 6;
                f.sway = random.nextFloat() * 6.28f; f.color = VIVID[random.nextInt(VIVID.length)];
                confetti.add(f);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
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
            if (piano != null) { piano.release(); piano = null; }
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
            doneT += dt; hintT += dt; lastNoteT += dt; prevNoteT += dt; wiggleT += dt; readyT += dt;
            for (int i = 0; i < SEMIS; i++) pressT[i] += dt;
            selPulse = Math.max(0, selPulse - dt * 3);
            hudPulse = Math.max(0, hudPulse - dt * 3);
            if (!wasReady && ready()) { wasReady = true; readyT = 0; }

            // 选框、行切换、落音符都用缓动追目标
            float ease = Math.min(1, dt * 16);
            selX += (selTargetX() - selX) * ease;
            rowE += (row - rowE) * ease;
            scroll += (scrollTarget - scroll) * Math.min(1, dt * 7);
            int sel = state == TITLE ? titleSel : state == SONGS ? songSel : menuSel;
            for (int i = 0; i < hl.length; i++) hl[i] += ((i == sel ? 1 : 0) - hl[i]) * Math.min(1, dt * 12);

            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Note> it = notes.iterator(); it.hasNext(); ) { Note p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Ripple> it = ripples.iterator(); it.hasNext(); ) { Ripple r = it.next(); r.age += dt; if (r.age >= r.life) it.remove(); }
            float drag = (float) Math.exp(-4 * dt);
            for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
                Spark b = it.next(); b.age += dt;
                b.vx *= drag; b.vy = b.vy * drag + 300 * dt;   // 阻尼让火花冲出去后慢慢停住（自然的减速）
                b.x += b.vx * dt; b.y += b.vy * dt;
                if (b.age >= b.life) it.remove();
            }
            float cd = (float) Math.exp(-1.6f * dt);
            for (Iterator<Confetti> it = confetti.iterator(); it.hasNext(); ) {
                Confetti f = it.next(); f.age += dt;
                f.vx *= cd; f.vy = f.vy * cd + 520 * dt;
                f.x += (f.vx + (float) Math.sin(f.age * 4 + f.sway) * 60) * dt; f.y += f.vy * dt; f.rot += f.vr * dt;
                if (f.age >= f.life || f.y > H + 60) it.remove();
            }
            for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
                Pending p = it.next(); p.t -= dt;
                if (p.t <= 0) { hit(p.semi, 0.7f); it.remove(); }
            }
            if (state == DONE) {   // 星星一颗一颗蹦出来，每颗"叮"一下
                int shown = 0;
                for (int i = 0; i < 3; i++) if (doneT >= starTime(i)) shown++;
                if (shown > starsShown) { starsShown = shown; sound(Sfx.STAR); }
            }

            if (state != PLAY) return;
            if (mode == LEARN) {
                if (glideDelay >= 0) {
                    glideDelay -= dt;
                    if (glideDelay < 0 && idx < songLen()) selectSemi(Songs.NOTE[song][idx]);
                }
                if (finishDelay >= 0) {
                    finishDelay -= dt;
                    if (finishDelay < 0) finishSong();
                }
            } else if (mode == LISTEN) {   // 钢琴自己弹
                float beat = 60f / Songs.BPM[song];
                listenT += dt;
                int len = songLen();
                while (idx < len && listenT >= Songs.START[song][idx] * beat) {
                    int semi = Songs.NOTE[song][idx];
                    hit(semi, 0.8f);
                    selectSemi(semi);
                    scrollTarget = Songs.START[song][idx] + Songs.BEAT[song][idx];   // 这个音滑进琴键，下一个落到线上
                    idx++;
                    hudPulse = 1;
                }
                if (idx >= len && listenT >= Songs.TOTAL[song] * beat + 0.6f) finishSong();
            }
        }

        private static float starTime(int i) { return 0.75f + i * 0.2f; }

        // ------------------------------------------------------------ 缓动 / 小工具

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }
        private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
        private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
        private static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        private static int mix(int a, int b, float t) {
            return Color.argb(255,
                    (int) lerp(Color.red(a), Color.red(b), t),
                    (int) lerp(Color.green(a), Color.green(b), t),
                    (int) lerp(Color.blue(a), Color.blue(b), t));
        }

        /** 琴键下沉量：快速按下（easeOutCubic），再用 easeOutBack 弹回来（会微微回弹过头一点）。 */
        private float pressAmt(int semi) {
            float t = pressT[semi];
            if (t < 0.05f) return easeOutCubic(t / 0.05f);
            if (t < 0.5f) return 1 - easeOutBack((t - 0.05f) / 0.45f);
            return 0;
        }

        private boolean isTarget(int semi) {
            return mode == LEARN && (state == PLAY || state == PAUSE) && idx < songLen() && finishDelay < 0 && Songs.NOTE[song][idx] == semi;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(225, 245, 254), Color.rgb(252, 228, 236), Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            drawBokeh(c);
            boolean inGame = state == PLAY || state == PAUSE || state == DONE;
            if (inGame && mode != FREE) drawLane(c);
            if (inGame && mode == FREE) drawFree(c);
            drawPiano(c);
            drawRipples(c);
            drawNotes(c);
            drawSparks(c);
            if (state == PLAY || state == PAUSE) drawPointer(c);
            if (inGame) drawHud(c);
            if (state != PLAY) drawCard(c);
            drawPops(c);   // 飘字画在卡片上面（比如"马上就好～"）
            drawConfetti(c);
            c.restore();
        }

        /** 背景里慢慢上下飘的彩色光斑。 */
        private void drawBokeh(Canvas c) {
            for (int i = 0; i < 9; i++) {
                float x = ((i * 211 + time * (6 + i * 2)) % 1800) - 100;
                float y = 150 + (i * 97 % 240) + 14 * (float) Math.sin(time * 0.7f + i);
                float r = 26 + (i * 37 % 44);
                paint.setColor(alpha(PASTEL[(i * 4) % 15], 110));
                c.drawCircle(x, y, r, paint);
            }
        }

        private void drawPiano(Canvas c) {
            paint.setColor(Color.argb(40, 80, 40, 120));   // 地上的影子
            rect.set(CASE_L + 20, CASE_B - 12, CASE_R - 20, CASE_B + 26);
            c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(caseShader);
            rect.set(CASE_L, CASE_T, CASE_R, CASE_B);
            c.drawRoundRect(rect, 34, 34, paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(74, 50, 110));   // 琴键下面的凹槽
            rect.set(KX0 - 6, KY - 4, KX0 + WHITES * KW + 6, KY + KH + 8);
            c.drawRoundRect(rect, 14, 14, paint);

            for (int i = 0; i < WHITES; i++) drawWhite(c, i);
            drawTargetGlow(c, false);
            if (rowE < 0.5f) drawSelector(c);   // 选白键时框画在黑键下面，不压住黑键
            for (int b = 0; b < BLACKS; b++) drawBlack(c, b);
            drawTargetGlow(c, true);
            if (rowE >= 0.5f) drawSelector(c);

            paint.setColor(Color.rgb(126, 87, 194));   // 琴盖横条，挡住琴键根部
            c.drawPath(railPath, paint);
            paint.setColor(Color.rgb(236, 64, 122));   // 红色绒布条
            rect.set(KX0 - 6, KY - 7, KX0 + WHITES * KW + 6, KY + 1);
            c.drawRoundRect(rect, 4, 4, paint);
            text.setTextSize(26);
            text.setColor(Color.rgb(255, 236, 179));
            c.drawText("♪ 小小钢琴 ♪", CARD_CX, 456, text);
        }

        private void drawWhite(Canvas c, int i) {
            int semi = whiteSemi[i];
            float p = pressAmt(semi), t = pressT[semi];
            c.save();
            c.translate(KX0 + (i + 0.5f) * KW, KY + 12 * p);
            c.scale(1 + 0.03f * p, 1 - 0.035f * p);   // 按下去时压扁一点，弹回时会稍微拉长
            float hw = KW / 2 - 3;
            paint.setColor(mix(PASTEL[i], Color.BLACK, 0.18f));   // 底部厚边
            rect.set(-hw, -20, hw, KH);
            c.drawRoundRect(rect, 16, 16, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(keyShader[i]);
            rect.set(-hw, -20, hw, KH - 12 + 6 * Math.max(0, p));
            c.drawRoundRect(rect, 16, 16, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(90, 255, 255, 255));   // 左边的高光
            rect.set(-hw + 6, 6, -hw + 13, KH - 40);
            c.drawRoundRect(rect, 4, 4, paint);
            if (isTarget(semi)) {   // 该按的键：一呼一吸地发亮
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 6);
                paint.setColor(alpha(VIVID[i], (int) (50 + 70 * pulse)));
                rect.set(-hw, -20, hw, KH - 12);
                c.drawRoundRect(rect, 16, 16, paint);
            }
            if (t < 0.5f) {   // 按下瞬间的白光，缓缓退掉
                paint.setColor(Color.argb((int) (150 * (1 - easeOutCubic(t / 0.5f))), 255, 255, 255));
                rect.set(-hw, -20, hw, KH - 12);
                c.drawRoundRect(rect, 16, 16, paint);
            }
            // 小动物 + 唱名 + 简谱数字（高八度在数字上面加点）
            emoji.setTextSize(44);
            emoji.setAlpha(255);
            c.drawText(ANIMALS[i], 0, 262, emoji);
            text.setTextSize(28);
            text.setColor(INK);
            c.drawText(SOLFA[i % 7], 0, 302, text);
            text.setTextSize(20);
            text.setColor(Color.argb(170, 74, 52, 112));
            c.drawText(String.valueOf(i % 7 + 1), 0, 330, text);
            paint.setColor(Color.argb(170, 74, 52, 112));
            int dots = i / 7;
            for (int d = 0; d < dots; d++) c.drawCircle((d - (dots - 1) / 2f) * 7, 309, 2.6f, paint);
            c.restore();
        }

        private void drawBlack(Canvas c, int b) {
            int semi = blackSemi[b];
            float p = pressAmt(semi), t = pressT[semi];
            c.save();
            c.translate(semiX[semi], KY + 9 * p);
            c.scale(1 + 0.04f * p, 1 - 0.04f * p);
            float hw = BW / 2;
            paint.setColor(Color.argb(70, 0, 0, 0));   // 投影
            rect.set(-hw + 4, -20, hw + 4, BH + 6);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(blackShader);
            rect.set(-hw, -20, hw, BH);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(110, 96, 136));   // 底部斜面
            rect.set(-hw + 5, BH - 26, hw - 5, BH - 7);
            c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(-hw + 7, 8, -hw + 13, BH - 40);
            c.drawRoundRect(rect, 3, 3, paint);
            int col = VIVID[semiColor[semi]];
            if (isTarget(semi)) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 6);
                paint.setColor(alpha(col, (int) (90 + 90 * pulse)));
                rect.set(-hw, -20, hw, BH);
                c.drawRoundRect(rect, 10, 10, paint);
            }
            if (t < 0.5f) {   // 按下时染上颜色，再慢慢褪回去
                paint.setColor(alpha(col, (int) (220 * (1 - easeOutCubic(t / 0.5f)))));
                rect.set(-hw, -20, hw, BH);
                c.drawRoundRect(rect, 10, 10, paint);
            }
            c.restore();
        }

        private void drawTargetGlow(Canvas c, boolean black) {
            if (!(mode == LEARN && (state == PLAY || state == PAUSE) && idx < songLen() && finishDelay < 0)) return;
            int semi = Songs.NOTE[song][idx];
            if (semiBlack[semi] != black) return;
            float x = semiX[semi], pulse = 0.5f + 0.5f * (float) Math.sin(time * 6);
            float hw = black ? BW / 2 + 6 : KW / 2 + 2, bottom = black ? KY + BH + 8 : KY + KH + 6;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 + 5 * pulse);
            paint.setColor(alpha(VIVID[semiColor[semi]], (int) (140 + 100 * pulse)));
            rect.set(x - hw, KY - 2, x + hw, bottom);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 选框：白键 / 黑键两种大小之间平滑过渡。 */
        private void drawSelector(Canvas c) {
            if (!(state == PLAY || state == PAUSE)) return;
            float e = clamp01(rowE);
            float hw = lerp(KW / 2 + 1, BW / 2 + 7, e), top = KY - 4, bottom = lerp(KY + KH + 6, KY + BH + 9, e);
            float k = 1 + 0.05f * (float) Math.sin(selPulse * Math.PI);
            c.save();
            c.scale(k, k, selX, (top + bottom) / 2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 5)), 255, 193, 7));
            rect.set(selX - hw, top, selX + hw, bottom);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        /** 琴下面一上一下轻轻晃的小箭头，跟着选框滑动。 */
        private void drawPointer(Canvas c) {
            float bob = 5 * (float) Math.sin(time * 5), k = 1 + 0.18f * (float) Math.sin(selPulse * Math.PI);
            float x = selX, y = 852 + bob;
            c.save();
            c.scale(k, k, x, y + 15);
            path.reset();
            path.moveTo(x, y); path.lineTo(x + 18, y + 28); path.lineTo(x - 18, y + 28); path.close();
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(8);
            paint.setColor(GOLD);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawRipples(Canvas c) {
            paint.setStyle(Paint.Style.STROKE);
            for (Ripple r : ripples) {
                float e = easeOutCubic(r.age / r.life);
                float rx = (r.black ? 34 : 50) + 80 * e, ry = 14 + 34 * e;
                paint.setStrokeWidth(8 * (1 - e) + 1);
                paint.setColor(alpha(r.color, (int) (210 * (1 - e))));
                rect.set(r.x - rx, KY - 10 - ry, r.x + rx, KY - 10 + ry);
                c.drawOval(rect, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        /** 飘起来的音符：弹出（easeOutBack）→ 减速上浮、左右轻摆（easeOutCubic）→ 淡出。 */
        private void drawNotes(Canvas c) {
            for (Note p : notes) {
                float t = p.age / p.life, e = easeOutCubic(t);
                float k = easeOutBack(Math.min(1, p.age / 0.25f));
                float x = p.x + p.dx * e + 10 * (float) Math.sin(p.age * 5 + p.phase) * e;
                float y = p.y - p.rise * e;
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - easeInCubic((t - 0.6f) / 0.4f)));
                c.save();
                c.translate(x, y);
                c.rotate(p.rot * e);
                c.scale(k, k);
                text.setTextSize(p.size);
                text.setColor(Color.argb(a / 3, 255, 255, 255));
                c.drawText(p.g, 2, 3, text);
                text.setColor(alpha(p.color, a));
                c.drawText(p.g, 0, 0, text);
                c.restore();
            }
        }

        private void drawSparks(Canvas c) {
            for (Spark b : sparks) {
                float t = b.age / b.life;
                int a = (int) (255 * (1 - easeInCubic(t)));
                float k = easeOutBack(Math.min(1, b.age / 0.2f)) * (1 - 0.4f * t);
                if (b.star) {
                    text.setTextSize(b.size * k);
                    text.setColor(alpha(b.color, a));
                    c.drawText("★", b.x, b.y + b.size * 0.35f * k, text);
                } else {
                    paint.setColor(alpha(b.color, a));
                    c.drawCircle(b.x, b.y, 6 * k, paint);
                }
            }
        }

        private void drawPops(Canvas c) {
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size);
                c.save();
                c.scale(k, k, p.x, y);
                text.setColor(Color.argb(a, 255, 255, 255));
                c.drawText(p.s, p.x + 3, y + 3, text);
                text.setColor(alpha(p.color, a));
                c.drawText(p.s, p.x, y, text);
                c.restore();
            }
        }

        private void drawConfetti(Canvas c) {
            for (Confetti f : confetti) {
                float t = f.age / f.life;
                int a = (int) (255 * (t < 0.75f ? 1 : 1 - easeInCubic((t - 0.75f) / 0.25f)));
                c.save();
                c.translate(f.x, f.y);
                c.rotate(f.rot);
                c.scale((float) Math.cos(f.age * 6 + f.sway), 1);   // 翻来翻去的纸片
                paint.setColor(alpha(f.color, a));
                rect.set(-f.w / 2, -f.h / 2, f.w / 2, f.h / 2);
                c.drawRoundRect(rect, 3, 3, paint);
                c.restore();
            }
        }

        /** 跟着弹 / 听一听：音符从上往下落到琴键上（等小朋友按，不催）。 */
        private void drawLane(Canvas c) {
            int[] ns = Songs.NOTE[song];
            float[] st = Songs.START[song], bt = Songs.BEAT[song];
            float left = KX0 - 14, right = KX0 + WHITES * KW + 14;
            paint.setColor(Color.argb(30, 120, 80, 160));   // 每列淡淡的分隔线
            for (int i = 1; i < WHITES; i++) { float x = KX0 + i * KW; c.drawRect(x - 1, LANE_TOP - 10, x + 1, LANE_BOT, paint); }
            paint.setColor(Color.argb(160, 255, 255, 255));   // 落点线
            rect.set(left, LANE_BOT - 3, right, LANE_BOT + 5);
            c.drawRoundRect(rect, 4, 4, paint);
            c.save();
            c.clipRect(left, LANE_TOP - 60, right, LANE_BOT + 2);
            for (int i = 0; i < ns.length; i++) {
                float bottom = LANE_BOT - (st[i] - scroll) * PX_BEAT - 3;
                float hgt = Math.max(30, bt[i] * PX_BEAT - 6), top = bottom - hgt;
                if (bottom < LANE_TOP - 50) break;   // 后面的音更靠上，看不见了
                if (top > LANE_BOT + 2) continue;    // 已经滑进琴键里了
                int semi = ns[i];
                float cx = semiX[semi], bw = semiBlack[semi] ? 52 : 74;
                int a = (int) (255 * clamp01((bottom - LANE_TOP + 40) / 80f));   // 从顶上淡入
                boolean target = isTarget(semi) && i == idx;
                c.save();
                if (target) {   // 该按的音符：一蹦一跳，落地时压扁（squash & stretch）
                    float ph = (time % 0.8f) / 0.8f, hop = (float) Math.sin(ph * Math.PI);
                    float squash = (float) Math.pow(1 - hop, 6);
                    c.translate(0, -14 * hop);
                    c.scale(1 - 0.05f * hop + 0.12f * squash, 1 + 0.07f * hop - 0.12f * squash, cx, bottom);
                    if (wiggleT < 0.45f) c.rotate(9 * (float) Math.sin(wiggleT * 28) * (1 - easeOutCubic(wiggleT / 0.45f)), cx, bottom - hgt / 2);
                }
                int col = VIVID[semiColor[semi]];
                rect.set(cx - bw / 2, top, cx + bw / 2, bottom);
                float r = Math.min(hgt / 2, bw / 2);
                paint.setColor(alpha(semiBlack[semi] ? mix(col, Color.BLACK, 0.3f) : col, a));
                c.drawRoundRect(rect, r, r, paint);
                paint.setColor(alpha(Color.WHITE, a * 90 / 255));
                rect.set(cx - bw / 2 + 9, top + 5, cx + bw / 2 - 9, top + Math.min(14, hgt * 0.35f));
                c.drawRoundRect(rect, 5, 5, paint);
                if (target) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5);
                    paint.setColor(Color.WHITE);
                    rect.set(cx - bw / 2, top, cx + bw / 2, bottom);
                    c.drawRoundRect(rect, r, r, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                float ts = hgt < 40 ? 20 : 24;
                text.setTextSize(ts);
                text.setColor(alpha(Color.WHITE, a));
                c.drawText(semiName[semi], cx, (top + bottom) / 2 + ts * 0.36f, text);
                c.restore();
            }
            c.restore();
        }

        /** 自由弹：上方大大地显示刚弹的音（小动物 + 唱名）。 */
        private void drawFree(Canvas c) {
            if (lastNote < 0) {
                float bob = 8 * (float) Math.sin(time * 3);
                emoji.setTextSize(110);
                emoji.setAlpha(255);
                c.drawText("🎹", CARD_CX, 290 + bob, emoji);
                text.setTextSize(40);
                text.setColor(PURPLE);
                c.drawText("按 OK 弹琴吧～", CARD_CX, 370 + bob, text);
                return;
            }
            if (prevNote >= 0 && lastNoteT < 0.25f) {   // 上一个音缩小上浮淡出
                float e = easeOutCubic(lastNoteT / 0.25f);
                drawBigNote(c, prevNote, 1 - 0.3f * e, (int) (255 * (1 - e)), -30 * e);
            }
            drawBigNote(c, lastNote, easeOutBack(Math.min(1, lastNoteT / 0.3f)), 255, 0);
        }

        private void drawBigNote(Canvas c, int semi, float k, int a, float dy) {
            int col = VIVID[semiColor[semi]];
            c.save();
            c.translate(0, dy);
            c.scale(k, k, CARD_CX, 280);
            paint.setColor(alpha(semiBlack[semi] ? mix(col, Color.BLACK, 0.25f) : PASTEL[semiColor[semi]], a * 200 / 255));
            c.drawCircle(CARD_CX, 270, 120, paint);
            emoji.setTextSize(120);
            emoji.setAlpha(a);
            c.drawText(semiBlack[semi] ? "🎵" : ANIMALS[semiColor[semi]], CARD_CX, 300, emoji);
            emoji.setAlpha(255);
            text.setTextSize(54);
            text.setColor(alpha(Color.WHITE, a));
            c.drawText(semiName[semi], CARD_CX + 3, 383, text);
            text.setColor(alpha(col, a));
            c.drawText(semiName[semi], CARD_CX, 380, text);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(205, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 30, cy = 52, left = 40, right = W - 40;
            float bump = 1 + 0.1f * (float) Math.sin(hudPulse * Math.PI);
            float wl = pw(hudLeft, size);
            pill(c, left + wl / 2, cy, hudLeft, size, INK, 1, wl);
            String r;
            float wr;
            if (mode == FREE) { r = "弹了 " + played + " 下"; wr = Math.max(pw("弹了 8888 下", size), pw(r, size)); }
            else { r = "进度 " + idx + "/" + songLen(); wr = Math.max(pw("进度 88/88", size), pw(r, size)); }
            pill(c, right - wr / 2, cy, r, size, PURPLE, bump, wr);
            if (state == PLAY && hintT < 6) {   // 开头几秒的操作提示，淡入淡出
                float a = hintT < 0.4f ? easeOutCubic(hintT / 0.4f) : hintT > 5.2f ? 1 - easeOutCubic((hintT - 5.2f) / 0.8f) : 1;
                String hs = mode == FREE ? "◀ ▶ 选琴键 · OK 弹 · ▲ 黑键 ▼ 白键"
                        : mode == LEARN ? "按发光的琴键 · 弹错了也没关系" : "钢琴弹给你听，听完再跟着弹";
                text.setTextSize(26);
                text.setColor(alpha(INK, (int) (220 * a)));
                c.drawText(hs, CARD_CX, cy + 10 + 8 * (1 - a), text);
            }
        }

        // ------------------------------------------------------------ 卡片

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            if (t <= 0) return;
            boolean light = state == TITLE || state == SONGS;
            paint.setColor(Color.argb((int) ((light ? 30 : 70) * Math.min(1, t * 1.5f)), 60, 30, 90));
            c.drawRect(-ox / s, -oy / s, (getWidth() - ox) / s, (getHeight() - oy) / s, paint);
            float e = easeOutBack(t), cy = (CARD_T + CARD_B) / 2;
            c.save();
            c.translate(0, (1 - e) * 60);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, CARD_CX, cy);
            paint.setColor(Color.argb(45, 60, 30, 90));
            rect.set(CARD_L + 6, CARD_T + 10, CARD_R + 6, CARD_B + 10);
            c.drawRoundRect(rect, 36, 36, paint);
            paint.setColor(Color.argb(248, 255, 255, 255));
            rect.set(CARD_L, CARD_T, CARD_R, CARD_B);
            c.drawRoundRect(rect, 36, 36, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            paint.setColor(Color.rgb(206, 147, 216));
            c.drawRoundRect(rect, 36, 36, paint);
            paint.setStyle(Paint.Style.FILL);
            switch (state) {
                case TITLE: drawTitleCard(c); break;
                case SONGS: drawSongsCard(c); break;
                case PAUSE: drawPauseCard(c); break;
                case DONE: drawDoneCard(c); break;
            }
            c.restore();
        }

        private void drawTitleCard(Canvas c) {
            // 标题：每个字轮流轻轻跳一下
            String title = "小小钢琴";
            text.setTextSize(72);
            float x = CARD_CX - text.measureText(title) / 2;
            for (int i = 0; i < title.length(); i++) {
                String ch = title.substring(i, i + 1);
                float cw = text.measureText(ch);
                float hop = (float) Math.max(0, Math.sin(time * 3 - i * 0.7f));
                text.setColor(VIVID[(i * 4 + 1) % 15]);
                c.drawText(ch, x + cw / 2, 180 - 14 * hop * hop, text);
                x += cw;
            }
            text.setTextSize(24);
            text.setColor(Color.argb(170, 74, 52, 112));
            c.drawText("已经学会 " + doneCount + "/" + Songs.count() + " 首歌 ⭐", CARD_CX, 214, text);
            for (int i = 0; i < 3; i++) drawModeTile(c, i, CARD_CX + (i - 1) * 330, 295);
            float a = ready() ? easeOutCubic(clamp01(readyT / 0.4f)) : 0;
            text.setTextSize(26);
            if (a < 1) {   // 准备中：三个小点依次跳
                text.setColor(alpha(INK, (int) (220 * (1 - a))));
                c.drawText("钢琴准备中", CARD_CX - 24, 398, text);
                for (int d = 0; d < 3; d++) {
                    float hop = (float) Math.max(0, Math.sin(time * 6 - d * 0.8f));
                    paint.setColor(alpha(PURPLE, (int) (220 * (1 - a))));
                    c.drawCircle(CARD_CX + 76 + d * 16, 390 - 8 * hop, 4.5f, paint);
                }
            }
            if (a > 0) {
                text.setColor(alpha(INK, (int) (220 * a)));
                c.drawText("◀ ▶ 选玩法 · OK 开始 · 数字键 1~8 直接弹", CARD_CX, 398 + 10 * (1 - a), text);
            }
        }

        private void drawModeTile(Canvas c, int i, float cx, float cy) {
            float k = 1 + 0.08f * hl[i], tw = 300, th = 130;
            boolean on = titleSel == i;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(mix(Color.rgb(246, 241, 252), PASTEL[i * 5 + 1], hl[i]));
            rect.set(cx - tw / 2, cy - th / 2, cx + tw / 2, cy + th / 2);
            c.drawRoundRect(rect, 26, 26, paint);
            if (on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5);
                paint.setColor(VIVID[i * 5 + 1]);
                c.drawRoundRect(rect, 26, 26, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float bob = on ? 4 * (float) Math.sin(time * 4) : 0;
            emoji.setTextSize(54);
            emoji.setAlpha(255);
            c.drawText(MODE_ICONS[i], cx - 95, cy + 20 + bob, emoji);
            text.setTextSize(40);
            text.setColor(INK);
            c.drawText(MODE_NAMES[i], cx + 32, cy + 2, text);
            text.setTextSize(21);
            text.setColor(Color.argb(170, 74, 52, 112));
            c.drawText(MODE_DESC[i], cx + 32, cy + 38, text);
            c.restore();
        }

        private void drawSongsCard(Canvas c) {
            text.setTextSize(44);
            text.setColor(PURPLE);
            c.drawText(MODE_ICONS[mode] + " " + MODE_NAMES[mode] + " · 选一首歌", CARD_CX, 150, text);
            float tw = 196, gap = 14, x0 = CARD_CX - (Songs.count() * tw + (Songs.count() - 1) * gap) / 2;
            for (int i = 0; i < Songs.count(); i++) {
                float cx = x0 + i * (tw + gap) + tw / 2, cy = 258, th = 160, k = 1 + 0.08f * hl[i];
                boolean on = songSel == i;
                c.save();
                c.scale(k, k, cx, cy);
                paint.setColor(mix(Color.rgb(246, 241, 252), PASTEL[(i * 3) % 15], hl[i]));
                rect.set(cx - tw / 2, cy - th / 2, cx + tw / 2, cy + th / 2);
                c.drawRoundRect(rect, 24, 24, paint);
                if (on) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5);
                    paint.setColor(VIVID[(i * 3) % 15]);
                    c.drawRoundRect(rect, 24, 24, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                float bob = on ? 4 * (float) Math.sin(time * 4) : 0;
                emoji.setTextSize(52);
                emoji.setAlpha(255);
                c.drawText(Songs.ICONS[i], cx, cy - 12 + bob, emoji);
                text.setTextSize(24);
                text.setColor(INK);
                c.drawText(Songs.NAMES[i], cx, cy + 32, text);
                text.setTextSize(20);
                text.setColor(GOLD);
                c.drawText(Songs.LEVEL[i] == 1 ? "★☆☆" : Songs.LEVEL[i] == 2 ? "★★☆" : "★★★", cx, cy + 62, text);
                if (done[i]) {   // 学会了的歌：右上角一个小徽章
                    paint.setColor(GOLD);
                    c.drawCircle(cx + tw / 2 - 18, cy - th / 2 + 18, 19, paint);
                    text.setTextSize(22);
                    text.setColor(Color.WHITE);
                    c.drawText("✓", cx + tw / 2 - 18, cy - th / 2 + 26, text);
                }
                c.restore();
            }
            text.setTextSize(24);
            text.setColor(Color.argb(210, 74, 52, 112));
            c.drawText("◀ ▶ 选歌 · OK 开始 · 返回 上一步", CARD_CX, mode == LEARN ? 374 : 390, text);
            if (mode == LEARN) {
                text.setTextSize(22);
                text.setColor(PURPLE);
                c.drawText("▲ ▼ 自动移到下一个键：" + (guide ? "开" : "关"), CARD_CX, 405, text);
            }
        }

        private void drawPauseCard(Canvas c) {
            text.setTextSize(60);
            text.setColor(PURPLE);
            c.drawText("休息一下", CARD_CX, 172, text);
            String sub = mode == FREE ? "已经弹了 " + played + " 个音"
                    : mode == LEARN ? "《" + Songs.NAMES[song] + "》弹到第 " + idx + "/" + songLen() + " 个音"
                    : "《" + Songs.NAMES[song] + "》";
            text.setTextSize(26);
            text.setColor(Color.argb(190, 74, 52, 112));
            c.drawText(sub, CARD_CX, 220, text);
            drawOptions(c, menuItems(), 292, 32);
            text.setTextSize(24);
            text.setColor(Color.argb(200, 74, 52, 112));
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按 返回 退出", CARD_CX, 386, text);
        }

        private void drawDoneCard(Canvas c) {
            // 横幅：弹出 + 轻轻浮动
            float bk = easeOutBack(clamp01((doneT - 0.35f) / 0.4f));
            float fl = 4 * (float) Math.sin(doneT * 2.5f);
            c.save();
            c.scale(bk, bk, CARD_CX, 160);
            text.setTextSize(72);
            String banner = mode == LEARN ? "弹完啦！" : "听完啦！";
            text.setColor(Color.argb(60, 106, 63, 181));
            c.drawText(banner, CARD_CX + 4, 184 + fl, text);
            text.setColor(VIVID[7]);
            c.drawText(banner, CARD_CX, 180 + fl, text);
            c.restore();
            // 三颗星星依次蹦出来（跟着弹是金星星，听一听是彩色音符）
            for (int i = 0; i < 3; i++) {
                float t = clamp01((doneT - starTime(i)) / 0.4f);
                if (t <= 0) continue;
                float k = easeOutBack(t), rot = -90 * (1 - easeOutCubic(t));
                float x = CARD_CX + (i - 1) * 110, y = i == 1 ? 262 : 272, size = i == 1 ? 76 : 62;
                c.save();
                c.translate(x, y);
                c.rotate(rot);
                c.scale(k, k);
                text.setTextSize(size);
                String g = mode == LEARN ? "★" : GLYPHS[i % 2];
                text.setColor(Color.argb(70, 120, 60, 0));
                c.drawText(g, 3, size * 0.35f + 3, text);
                text.setColor(mode == LEARN ? GOLD : VIVID[i * 5 + 2]);
                c.drawText(g, 0, size * 0.35f, text);
                c.restore();
            }
            float oa = clamp01((doneT - 1.0f) / 0.3f);   // 选项稍后再出现，避免误按
            if (oa > 0) {
                c.save();
                float ok = easeOutBack(oa);
                c.scale(0.8f + 0.2f * ok, 0.8f + 0.2f * ok, CARD_CX, 338);
                drawOptions(c, menuItems(), 338, 28);
                c.restore();
                text.setTextSize(22);
                text.setColor(Color.argb((int) (200 * oa), 74, 52, 112));
                c.drawText(mode == LEARN ? "《" + Songs.NAMES[song] + "》学会啦 · ◀ ▶ 选择 · OK 确定" : "◀ ▶ 选择 · OK 确定", CARD_CX, 400, text);
            }
        }

        /** 一排选项胶囊，选中的放大（缓动）并填充紫色。 */
        private void drawOptions(Canvas c, String[] items, float cy, float size) {
            text.setTextSize(size);
            float gap = 26, total = 0;
            for (String it : items) total += text.measureText(it) + size * 1.6f;
            total += gap * (items.length - 1);
            float x = CARD_CX - total / 2, ph = size * 1.8f;
            for (int i = 0; i < items.length; i++) {
                text.setTextSize(size);
                float pwid = text.measureText(items[i]) + size * 1.6f, cx = x + pwid / 2, k = 1 + 0.1f * hl[i];
                c.save();
                c.scale(k, k, cx, cy);
                paint.setColor(mix(Color.rgb(237, 231, 246), Color.rgb(126, 87, 194), hl[i]));
                rect.set(cx - pwid / 2, cy - ph / 2, cx + pwid / 2, cy + ph / 2);
                c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                text.setColor(mix(Color.rgb(94, 53, 177), Color.WHITE, hl[i]));
                c.drawText(items[i], cx, cy + size * 0.36f, text);
                c.restore();
                x += pwid + gap;
            }
        }
    }
}
