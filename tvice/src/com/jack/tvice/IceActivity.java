package com.jack.tvice;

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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Random;

/**
 * 冰上滑滑：小企鹅站在冰面上，按方向键它就一路滑过去，直到撞上石头或墙才停。
 * 把小鱼都吃掉，再滑进雪屋就过关。雪地会让它停下，冰窟窿要绕开（掉进去会被弹回来），
 * 箭头冰会把它转个方向，冰块可以被撞着滑走，还能把冰窟窿填平。
 * OK 撤销一步（可以一直撤），返回 / B / Start 暂停：继续、重玩、选关；暂停卡片上再按返回退出。
 * 宝宝模式（KidCare.baby()）：只有前 12 个简单关，停一会儿会用小脚印示范下一步往哪滑，进度单独记。
 */
public class IceActivity extends Activity {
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

    // ================================================================ 纯逻辑（不依赖安卓，桌面上也能跑测试）

    static final class Logic {
        static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
        final int w, h, start;
        final char[] t;                 // '#' 石头  '.' 冰  'S' 雪地  'O' 冰窟窿  'I' 雪屋  '^' '>' 'v' '<' 箭头
        final int[] fishPos, holePos, blockStart;

        /** 地图字符：P 企鹅（站在冰上）F 小鱼 B 冰块，其余同上。 */
        Logic(String[] rows) {
            h = rows.length; w = rows[0].length();
            t = new char[w * h];
            int st = 0;
            ArrayList<Integer> f = new ArrayList<>(), o = new ArrayList<>(), b = new ArrayList<>();
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    char ch = rows[y].charAt(x);
                    int i = y * w + x;
                    if (ch == 'P') { st = i; ch = '.'; }
                    else if (ch == 'F') { f.add(i); ch = '.'; }
                    else if (ch == 'B') { b.add(i); ch = '.'; }
                    else if (ch == 'O') o.add(i);
                    t[i] = ch;
                }
            start = st;
            fishPos = toArr(f); holePos = toArr(o); blockStart = toArr(b);
        }

        private static int[] toArr(ArrayList<Integer> l) { int[] a = new int[l.size()]; for (int i = 0; i < a.length; i++) a[i] = l.get(i); return a; }

        static final class State {
            int p, fish, filled;
            int[] blocks;
            State copy() { State s = new State(); s.p = p; s.fish = fish; s.filled = filled; s.blocks = blocks.clone(); return s; }
            long key() {
                long k = p | ((long) fish << 7) | ((long) filled << 15);
                int[] b = blocks.clone();
                java.util.Arrays.sort(b);
                int sh = 23;
                for (int v : b) { k |= (long) (v < 0 ? 127 : v) << sh; sh += 7; }
                return k;
            }
        }

        static final class Move {
            State next;                 // 掉进冰窟窿时为 null（这一步不算）
            boolean moved, fell, won, bumpIgloo;
            int[] path;                 // 企鹅经过的格子（含起点）
            int[] fishAt;               // 每条鱼在 path 的第几格被吃到，-1 = 这步没吃
            int block = -1;             // 被撞走的冰块编号
            int[] blockPath;
            int filledHole = -1;        // 冰块填平的冰窟窿编号
            int lastDir;
        }

        State initial() {
            State s = new State();
            s.p = start; s.blocks = blockStart.clone();
            return s;
        }

        int allFish() { return (1 << fishPos.length) - 1; }

        int nb(int cell, int d) {
            int x = cell % w + DX[d], y = cell / w + DY[d];
            return x < 0 || y < 0 || x >= w || y >= h ? -1 : y * w + x;
        }

        static int arrowDir(char c) { return c == '^' ? 0 : c == '>' ? 1 : c == 'v' ? 2 : c == '<' ? 3 : -1; }

        int holeIdx(int cell) { for (int i = 0; i < holePos.length; i++) if (holePos[i] == cell) return i; return -1; }
        int fishIdx(int cell) { for (int i = 0; i < fishPos.length; i++) if (fishPos[i] == cell) return i; return -1; }
        int blockAt(State s, int cell) { for (int i = 0; i < s.blocks.length; i++) if (s.blocks[i] == cell) return i; return -1; }
        boolean holeOpen(State s, int cell) { int k = holeIdx(cell); return k >= 0 && ((s.filled >> k) & 1) == 0; }

        Move move(State s, int dir) {
            Move m = new Move();
            State n = s.copy();
            int[] path = new int[w * h * 4 + 2];
            int len = 0;
            m.fishAt = new int[fishPos.length];
            java.util.Arrays.fill(m.fishAt, -1);
            boolean[] seen = new boolean[w * h * 4];
            int x = s.p, d = dir;
            path[len++] = x;
            boolean blockMoved = false;
            while (true) {
                if (seen[x * 4 + d]) break;   // 箭头绕成圈：停在这里
                seen[x * 4 + d] = true;
                int nx = nb(x, d);
                if (nx < 0 || t[nx] == '#') break;
                if (t[nx] == 'I') {
                    if (n.fish == allFish()) { x = nx; path[len++] = x; m.won = true; }
                    else m.bumpIgloo = true;
                    break;
                }
                int b = blockAt(n, nx);
                if (b >= 0) { blockMoved = push(n, b, d, m); break; }
                x = nx;
                path[len++] = x;
                int f = fishIdx(x);
                if (f >= 0 && ((n.fish >> f) & 1) == 0) { n.fish |= 1 << f; m.fishAt[f] = len - 1; }
                if (holeOpen(n, x)) { m.fell = true; break; }
                if (t[x] == 'S') break;
                int a = arrowDir(t[x]);
                if (a >= 0) d = a;
            }
            m.lastDir = d;
            m.path = java.util.Arrays.copyOf(path, len);
            n.p = x;
            m.moved = len > 1 || blockMoved;
            m.next = m.fell ? null : n;
            return m;
        }

        /** 冰块被撞：一路滑到挡住为止；滑进冰窟窿就把它填平。返回冰块动没动。 */
        private boolean push(State n, int b, int dir, Move m) {
            int y = n.blocks[b], d = dir;
            int[] bp = new int[w * h * 4 + 2];
            int len = 0;
            bp[len++] = y;
            boolean[] seen = new boolean[w * h * 4];
            while (true) {
                if (seen[y * 4 + d]) break;
                seen[y * 4 + d] = true;
                int ny = nb(y, d);
                if (ny < 0 || t[ny] == '#' || t[ny] == 'I' || blockAt(n, ny) >= 0) break;
                int f = fishIdx(ny);
                if (f >= 0 && ((n.fish >> f) & 1) == 0) break;
                y = ny;
                bp[len++] = y;
                if (holeOpen(n, y)) { int k = holeIdx(y); n.filled |= 1 << k; m.filledHole = k; y = -1; break; }
                if (t[y] == 'S') break;
                int a = arrowDir(t[y]);
                if (a >= 0) d = a;
            }
            if (len <= 1) return false;
            n.blocks[b] = y;
            m.block = b;
            m.blockPath = java.util.Arrays.copyOf(bp, len);
            return true;
        }

        /** 宽搜最少步数，返回每一步的方向；无解返回 null。 */
        int[] solve(State s0, int limit) {
            HashMap<Long, Long> prev = new HashMap<>();   // key -> 上一个 key * 4 + 方向
            HashMap<Long, State> states = new HashMap<>();
            ArrayDeque<State> q = new ArrayDeque<>();
            long k0 = s0.key();
            prev.put(k0, -1L);
            q.add(s0);
            while (!q.isEmpty()) {
                State s = q.poll();
                long ks = s.key();
                for (int d = 0; d < 4; d++) {
                    Move m = move(s, d);
                    if (m.won) {
                        int cnt = 1;
                        long k = ks;
                        while (prev.get(k) != -1L) { cnt++; k = prev.get(k) >> 2; }
                        int[] out = new int[cnt];
                        out[cnt - 1] = d;
                        k = ks;
                        int i = cnt - 2;
                        while (prev.get(k) != -1L) { long pv = prev.get(k); out[i--] = (int) (pv & 3); k = pv >> 2; }
                        return out;
                    }
                    if (m.next == null || !m.moved) continue;
                    long kn = m.next.key();
                    if (prev.containsKey(kn)) continue;
                    prev.put(kn, (ks << 2) | d);
                    if (prev.size() > limit) return null;
                    q.add(m.next);
                }
            }
            return null;
        }
    }

    // ================================================================ 画面

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3;
        private static final int BABY_N = 12;

        // 关卡（P 企鹅 F 小鱼 I 雪屋 # 石头 S 雪地 O 冰窟窿 B 冰块 ^>v< 箭头 . 冰）。PAR = 宽搜出来的最少步数。
        private static final String[][] MAPS = {
                {".....", "P...I", "....."},
                {"...FI", ".P...", ".....", "#...."},
                {"...#..", "I.P.#.", "......", "..F.#."},
                {"I....S", ".#....", "...#..", "F...F.", "...P.."},
                {".......", "....PSF", ".F.....", "#.#....", "S.O...I"},
                {"...F...", "...P.I.", "....O..", "...#...", "O#..#F."},
                {".....<.", "F#..#..", "I.#..#.", "#......", "...F..P", ".#....."},
                {"I..P>...", ".....F..", "..#O....", "........", "........", "^F..#..."},
                {"..#.#.#", ".....#.", "..P....", "..I....", ".BF....", ".#..##."},
                {"##..#..I", "F.#..O..", ".......O", "....P...", ".......B", "........"},
                {"........", "#.....#.", "#S......", "..F.....", ".P..S...", ".F..F...", "I#..#.#."},
                {"...#v#.F.", "....I....", ".O......P", ".#.#.....", ".....#.F#", "....O....", "#......^#"},
                {"#....B.##", ".......#S", ".F#....#.", ".#.......", "........#", "..I.....F", "...#P#..."},
                {"O....B...", "F.....P..", "I..#...#.", "....B....", "#.#O...#.", "F#.......", ".......#."},
                {"....S.>..F", ".#......#.", ".....F#...", ".#...S....", "#.#.......", "v.....I>..", ".#....F.P."},
                {"#.#.......", "....B....#", ".#.I......", "....P..#.F", "..>F....B.", "^....#....", "..#.#....."},
                {"S.O...#...", ".#O.#.#.#.", "P.#.......", "...#O.....", "S......F..", "......F#..", "I.........", "#...F....."},
                {"..F.F.#...", "O.#.......", "O....#....", ".....#....", "...P...B..", "#.......I.", ".B........", "#.....O..."},
                {".^.F....###", "...F.....P#", "#.#v....#..", ".....<.....", "..........F", "....#.#..B.", "...........", "I....#....#"},
                {"#....F..#..", "....SI..F.O", "<...#....#.", ".....F.P.B.", "......B....", ".....O...v.", "#..........", ".#........."},
                {".......PI.F", ".....#.B...", "..O>.F..#.#", "....#....Ov", "#.#....S.S.", ".#.........", "#...O....F.", "........#.."},
                {".....#B.I.F.", "........O#..", "<#...F.S...#", "......F...#.", ".P#......#.<", "F#.....>B..#", "S.....O...#.", ".........#.."},
                {".....I..<.#.", "...FPF..S.#.", "...#........", ".#..vO.#.#S.", ".....F..vF..", "..........#.", "....#.#.O.B.", "......O...B."},
                {"PI.#.......#", ">...F....#..", "..#.^.<....#", ".F##.B.....S", "..O..F#O...#", "v.S..B......", "........SF..", ".....O#..#.."},
        };
        private static final int[] PAR = {1, 2, 3, 4, 5, 5, 5, 6, 5, 6, 7, 8, 9, 9, 10, 10, 11, 12, 12, 13, 14, 15, 16, 18};

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int nLevels = baby ? Math.min(BABY_N, MAPS.length) : MAPS.length;

        private Logic lg;
        private Logic.State st;
        private final ArrayList<Logic.State> history = new ArrayList<>();
        private int par;

        // 动画
        private Logic.Move mv;             // 正在播放的这一步
        private float mvT, penT, blkT;     // 已经播了多久；企鹅/冰块各自要多久
        private boolean lerping;           // 撤销：直线插值回去
        private Logic.State lerpFrom;
        private float lerpT;
        private float vpx, vpy, tumbleAt = -9, fallAt = -9, popAt = -9, winT = -1, bumpAt = -9, iglooBumpAt = -9, iglooOpenAt = -9;
        private int facing = 1, tumbleDir = 1, pendingDir = -1, slideDir = 1;
        private float[] fishGoneAt = new float[0];
        private int fishPending;           // 这一步吃到、但动画还没走到的鱼（按位）
        private boolean blockStarted, holeSplashed;

        // 提示（宝宝模式）
        private long hintKey = -1;
        private int hintDir = -1;
        private int[] hintPath;

        private final Ui ui = new Ui();
        private final Critter penguin = makePenguin();
        private final Art art;
        private float psq, psqV;   // 插画企鹅的压扁回弹（代码画的企鹅由角色库自己管）
        private float blinkAt = 2;   // 插画企鹅下次眨眼的时间
        private final RectF pengDst = new RectF();
        private final Random random = new Random();
        private final float[] flakeX = new float[50], flakeY = new float[50], flakeS = new float[50];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path star = new Path(), path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame;
        private int state = TITLE, level, unlocked, menuSel, winStars;
        private float time, cardT, cardAge, idleT, movePulse, fishPulse, selX = -1, selY;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("ice", Context.MODE_PRIVATE);
            art = new Art(context);
            unlocked = Math.min(nLevels - 1, prefs.getInt("unlocked" + sfx_, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sfx_, 0));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            for (int i = 0; i < flakeX.length; i++) { flakeX[i] = random.nextFloat() * W; flakeY[i] = random.nextFloat() * H; flakeS[i] = 0.5f + random.nextFloat(); }
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            lg = new Logic(MAPS[lv]);
            par = PAR[lv];
            st = lg.initial();
            history.clear();
            mv = null; lerping = false; pendingDir = -1;
            vpx = st.p % lg.w; vpy = st.p / lg.w;
            fishGoneAt = new float[lg.fishPos.length];
            java.util.Arrays.fill(fishGoneAt, -1);
            fishPending = 0;
            facing = 1; tumbleAt = fallAt = popAt = bumpAt = iglooBumpAt = iglooOpenAt = -9;
            winT = -1; newBest = false; hintKey = -1;
            ui.fx.clear();
        }

        private void setState(int s) { state = s; cardT = 0; cardAge = 0; selX = -1; }

        private void start(int lv) {
            level = lv;
            load(lv);
            setState(PLAY);
            idleT = 0;
            prefs.edit().putInt("level" + sfx_, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private boolean busy() { return mv != null || lerping || winT >= 0; }

        private void slide(int d) {
            if (d == 1) facing = 1; else if (d == 3) facing = -1;
            slideDir = d;
            Logic.Move m = lg.move(st, d);
            if (!m.moved && !m.won) {
                bumpAt = time; tumbleDir = d; penguin.poke(); psqV += 4;
                if (m.bumpIgloo) { iglooBumpAt = time; pop(cellX(lg.nb(st.p, d)), cellY(lg.nb(st.p, d)) - cs * 0.7f, "先吃小鱼", Color.rgb(255, 138, 101), 40); }
                sound(Sfx.BUMP);
                return;
            }
            mv = m; mvT = 0; blockStarted = false; holeSplashed = false;
            int L = m.path.length - 1;
            penT = L == 0 ? 0 : 0.12f + 0.075f * L;
            blkT = m.blockPath == null ? 0 : 0.1f + 0.07f * (m.blockPath.length - 1);
            fishPending = 0;
            for (int i = 0; i < m.fishAt.length; i++) if (m.fishAt[i] >= 0) fishPending |= 1 << i;
            if (!m.fell) {
                history.add(st);
                st = m.next;
                movePulse = 1;
            }
            if (L > 0) sound(Sfx.SLIDE);
        }

        private void undo() {
            if (history.isEmpty()) { sound(Sfx.BUMP); return; }
            finishAnim();
            lerpFrom = st;
            st = history.remove(history.size() - 1);
            for (int i = 0; i < fishGoneAt.length; i++) if (((st.fish >> i) & 1) == 0) fishGoneAt[i] = -1;
            lerping = true; lerpT = 0;
            movePulse = 1;
            sound(Sfx.UNDO);
        }

        private void finishAnim() {
            if (mv == null) return;
            for (int i = 0; i < fishGoneAt.length; i++) if (((fishPending >> i) & 1) != 0) fishGoneAt[i] = time - 1;
            fishPending = 0;
            mv = null;
            fallAt = -9;
            vpx = st.p % lg.w; vpy = st.p / lg.w;
        }

        private void win() {
            winStars = moves() <= par ? 3 : moves() <= par + 3 ? 2 : 1;
            int old = prefs.getInt("stars" + level + sfx_, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (winStars > old) e.putInt("stars" + level + sfx_, winStars);
            int bm = prefs.getInt("best" + level + sfx_, 0);
            if (bm == 0 || moves() < bm) { e.putInt("best" + level + sfx_, moves()); newBest = bm != 0; }
            if (level + 1 > unlocked && level + 1 < nLevels) { unlocked = level + 1; e.putInt("unlocked" + sfx_, unlocked); }
            e.apply();
            setState(WIN);
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private int moves() { return history.size(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { setState(PAUSE); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                setState(PAUSE); menuSel = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == WIN) { setState(TITLE); load(level); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            idleT = 0;
            if (isOk(k)) {
                if (state == PLAY) {
                    if (winT < 0 && (repeat == 0 || repeat % 4 == 0)) undo();   // 按住 OK 连续撤销
                } else if (repeat == 0) ok();
                return true;
            }
            int d;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: d = 0; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: d = 1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: d = 2; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: d = 3; break;
                default: return false;
            }
            if (repeat > 0) return true;   // 滑一下是单次操作
            if (state == PLAY) {
                if (busy()) { if (winT < 0) pendingDir = d; }   // 动画还没播完：记下来，播完再滑
                else slide(d);
                return true;
            }
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
            else if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
            else {
                int dx = d == 1 ? 1 : -1;
                if (state == TITLE) {
                    int nl = Math.max(0, Math.min(unlocked, level + dx));
                    if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
                } else if (state == PAUSE) { menuSel = (menuSel + dx + 3) % 3; sound(Sfx.CLICK); }
            }
            return true;
        }

        private void ok() {
            switch (state) {
                case TITLE: start(level); break;
                case PAUSE:
                    if (menuSel == 0) { state = PLAY; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) start(level);
                    else { setState(TITLE); load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (level + 1 < nLevels) start(level + 1);
                    else { setState(TITLE); level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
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
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            cardAge += dt;
            movePulse = Math.max(0, movePulse - dt * 4);
            fishPulse = Math.max(0, fishPulse - dt * 3);
            if (state == PLAY && !busy()) idleT += dt;
            for (int i = 0; i < flakeX.length; i++) {
                flakeY[i] += dt * 30 * flakeS[i];
                flakeX[i] += (float) Math.sin(time + i) * dt * 10;
                if (flakeY[i] > H + 10) { flakeY[i] = -10; flakeX[i] = random.nextFloat() * W; }
            }
            if (state == PLAY) updateAnim(dt);
            ui.fx.update(dt);
            updatePenguin(dt);
        }

        private void updateAnim(float dt) {
            if (lerping) {
                lerpT += dt / 0.25f;
                float e = easeInOutCubic(clamp01(lerpT));
                vpx = lerpFrom.p % lg.w + (st.p % lg.w - lerpFrom.p % lg.w) * e;
                vpy = lerpFrom.p / lg.w + (st.p / lg.w - lerpFrom.p / lg.w) * e;
                if (lerpT >= 1) { lerping = false; vpx = st.p % lg.w; vpy = st.p / lg.w; }
            } else if (mv != null) {
                mvT += dt;
                int L = mv.path.length - 1;
                float u = penT <= 0 ? L : easeInOutCubic(clamp01(mvT / penT)) * L;
                int seg = Math.min(L - 1, (int) u);
                if (L == 0) { vpx = mv.path[0] % lg.w; vpy = mv.path[0] / lg.w; }
                else {
                    float f = u - seg;
                    int a = mv.path[seg], b = mv.path[seg + 1];
                    vpx = a % lg.w + (b % lg.w - a % lg.w) * f;
                    vpy = a / lg.w + (b / lg.w - a / lg.w) * f;
                    int dxs = b % lg.w - a % lg.w;
                    if (dxs != 0) facing = dxs > 0 ? 1 : -1;
                }
                for (int i = 0; i < mv.fishAt.length; i++)   // 滑过小鱼：吃掉
                    if (((fishPending >> i) & 1) != 0 && u >= mv.fishAt[i] - 0.3f) {
                        fishPending &= ~(1 << i);
                        fishGoneAt[i] = time;
                        fishPulse = 1;
                        burst(cellX(lg.fishPos[i]), cellY(lg.fishPos[i]), 12, Color.rgb(255, 171, 64));
                        sound(Sfx.FISH);
                        if (Integer.bitCount(st.fish) == lg.fishPos.length && fishPending == 0 && !mv.fell) {
                            iglooOpenAt = time;
                            pop(W / 2, 200, "雪屋开门啦！", 0xFFFF9800, 56);
                        }
                    }
                boolean penDone = mvT >= penT;
                if (penDone && mv.fell) {
                    if (fallAt < 0 || fallAt < time - 5) {
                        fallAt = time;
                        burst(cellX(mv.path[L]), cellY(mv.path[L]), 16, Color.rgb(129, 212, 250));
                        sound(Sfx.SPLASH);
                        pop(cellX(mv.path[L]), cellY(mv.path[L]) - cs * 0.6f, "扑通！", 0xFF0288D1, 46);
                    }
                    if (time - fallAt > 0.7f) {   // 掉进冰窟窿：弹回原地，这步不算
                        fallAt = -9;
                        popAt = time; penguin.jump(1); psqV -= 7;
                        mv = null;
                        vpx = st.p % lg.w; vpy = st.p / lg.w;
                        for (int i = 0; i < fishGoneAt.length; i++) if (((st.fish >> i) & 1) == 0) fishGoneAt[i] = -1;
                        pop(W / 2, 200, "差一点点！", 0xFF1E88E5, 52);
                    }
                    return;
                }
                if (penDone && !blockStarted) {
                    blockStarted = true;
                    if (mv.won) { winT = 0; }
                    else {
                        tumbleAt = time; tumbleDir = mv.lastDir;
                        if (L > 0) penguin.land(1); psqV += 9;
                        if (L > 0) sound(Sfx.STOP);
                        if (mv.blockPath != null) sound(Sfx.PUSH);
                    }
                }
                boolean blkDone = mv.blockPath == null || mvT - penT >= blkT;
                if (blkDone && mv.filledHole >= 0 && !holeSplashed) {
                    holeSplashed = true;
                    int hc = lg.holePos[mv.filledHole];
                    burst(cellX(hc), cellY(hc), 14, Color.rgb(179, 229, 252));
                    sound(Sfx.FILL);
                }
                if (penDone && blkDone && !mv.won) {
                    mv = null;
                    vpx = st.p % lg.w; vpy = st.p / lg.w;
                    if (pendingDir >= 0) { int d = pendingDir; pendingDir = -1; slide(d); }
                }
            } else if (pendingDir >= 0 && winT < 0) { int d = pendingDir; pendingDir = -1; slide(d); }
            if (winT >= 0) {
                winT += dt;
                if (winT > 0.6f && winT - dt <= 0.6f) {
                    int ig = mv != null ? mv.path[mv.path.length - 1] : st.p;
                    burst(cellX(ig), cellY(ig), 24, Color.rgb(255, 241, 118));
                    pop(W / 2, 200, "到家啦！", 0xFFFF9800, 66);
                }
                if (winT > 1.5f) { mv = null; win(); }
            }
        }

        private void burst(float x, float y, int cnt, int color) {
            ui.fx.burst(x, y, color, cnt / 2, Ui.Fx.DOT);
            ui.fx.burst(x, y, color, cnt - cnt / 2);
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(x, y, s, color, size);
        }
        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        private static float easeOutBounce(float t) {
            if (t < 1 / 2.75f) return 7.5625f * t * t;
            if (t < 2 / 2.75f) { t -= 1.5f / 2.75f; return 7.5625f * t * t + 0.75f; }
            if (t < 2.5f / 2.75f) { t -= 2.25f / 2.75f; return 7.5625f * t * t + 0.9375f; }
            t -= 2.625f / 2.75f; return 7.5625f * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float cs, gx, gy;
        private float cellX(int i) { return gx + (i % lg.w + 0.5f) * cs; }
        private float cellY(int i) { return gy + (i / lg.w + 0.5f) * cs; }

        private void layout() {
            cs = Math.min(Math.min(1440f / lg.w, 640f / lg.h), 140);
            gx = W / 2 - cs * lg.w / 2;
            gy = 505 - cs * lg.h / 2;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float s = Math.min(w / W, h / H);
            ui.frame(s, (w - W * s) / 2, (h - H * s) / 2, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(100, 181, 246), Color.rgb(179, 229, 252), Color.rgb(225, 245, 254)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            if (!art.fill(c, "bg.jpg", 0, 0, w, h)) {
                paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留透明度把背景压暗
                paint.setShader(bg);
                c.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
            }
            c.save();
            c.translate(ui.ox, ui.oy);
            c.scale(ui.s, ui.s);
            layout();
            drawBoard(c);
            for (int i = 0; i < flakeX.length; i++) {   // 小雪花
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(flakeX[i], flakeY[i], 3 * flakeS[i], paint);
            }
            c.restore();
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY) drawCard(c);
        }

        private void drawStar(Canvas c, float x, float y, float r, int color) {
            paint.setColor(color);
            c.save();
            c.translate(x, y);
            c.scale(r, r);
            c.drawPath(star, paint);
            c.restore();
        }

        private void drawBoard(Canvas c) {
            // 雪堆围起来的边框
            paint.setColor(Color.rgb(236, 247, 255));
            rect.set(gx - 26, gy - 26, gx + cs * lg.w + 26, gy + cs * lg.h + 26);
            c.drawRoundRect(rect, 40, 40, paint);
            paint.setColor(Color.argb(60, 30, 90, 160));
            rect.set(gx - 6, gy - 6, gx + cs * lg.w + 6, gy + cs * lg.h + 6);
            c.drawRoundRect(rect, 18, 18, paint);
            for (int i = 0; i < lg.w * lg.h; i++) drawTile(c, i);
            // 冰块
            for (int b = 0; b < lg.blockStart.length; b++) {
                float bx, by, k = 1;
                boolean anim = mv != null && mv.block == b && blockStarted;
                if (anim) {
                    int L = mv.blockPath.length - 1;
                    float u = easeOutCubic(clamp01((mvT - penT) / blkT)) * L;
                    int seg = Math.min(L - 1, (int) u);
                    float f = u - seg;
                    int a = mv.blockPath[seg], bb = mv.blockPath[seg + 1];
                    bx = a % lg.w + (bb % lg.w - a % lg.w) * f;
                    by = a / lg.w + (bb / lg.w - a / lg.w) * f;
                    if (mv.filledHole >= 0 && u > L - 0.5f) k = 1 - easeInCubic(clamp01((u - (L - 0.5f)) * 2)) * 0.6f;   // 沉进冰窟窿
                    if (mv.filledHole >= 0 && mvT - penT >= blkT) continue;
                } else if (mv != null && mv.block == b && !blockStarted) {
                    int p0 = mv.blockPath[0];
                    bx = p0 % lg.w; by = p0 / lg.w;
                } else if (lerping && (lerpFrom.blocks[b] != st.blocks[b])) {
                    int f0 = lerpFrom.blocks[b], t0 = st.blocks[b];
                    if (t0 < 0) continue;
                    float e = easeInOutCubic(clamp01(lerpT));
                    if (f0 < 0) { bx = t0 % lg.w; by = t0 / lg.w; k = easeOutBack(clamp01(lerpT)); }
                    else { bx = f0 % lg.w + (t0 % lg.w - f0 % lg.w) * e; by = f0 / lg.w + (t0 / lg.w - f0 / lg.w) * e; }
                } else {
                    int p0 = st.blocks[b];
                    if (p0 < 0) continue;
                    bx = p0 % lg.w; by = p0 / lg.w;
                }
                drawBlock(c, gx + (bx + 0.5f) * cs, gy + (by + 0.5f) * cs, k);
            }
            // 小鱼
            for (int i = 0; i < lg.fishPos.length; i++) {
                boolean eaten = ((st.fish >> i) & 1) != 0 && ((fishPending >> i) & 1) == 0;
                if (mv != null && mv.fell && ((fishPending >> i) & 1) == 0 && fishGoneAt[i] >= 0 && ((st.fish >> i) & 1) == 0) eaten = true;
                float x = cellX(lg.fishPos[i]), y = cellY(lg.fishPos[i]);
                if (eaten) {
                    float p = fishGoneAt[i] < 0 ? 1 : clamp01((time - fishGoneAt[i]) / 0.45f);
                    if (p >= 1) continue;
                    drawFish(c, x, y - cs * 0.5f * easeOutCubic(p), 1 + 0.5f * easeOutBack(p), (int) (255 * (1 - p)));
                } else drawFish(c, x, y + (float) Math.sin(time * 3 + i) * cs * 0.04f, 1, 255);
            }
            drawHintPath(c);
            drawPenguin(c);
        }

        private void drawTile(Canvas c, int i) {
            float l = gx + (i % lg.w) * cs, t = gy + (i / lg.w) * cs, cx = l + cs / 2, cy = t + cs / 2;
            char ch = lg.t[i];
            boolean filled = ch == 'O' && !lg.holeOpen(st, i) && !(mv != null && mv.filledHole == lg.holeIdx(i) && !holeSplashed);
            // 冰面
            boolean even = ((i % lg.w) + (i / lg.w)) % 2 == 0;
            if (!art.fill(c, even ? "ice1.webp" : "ice2.webp", l, t, l + cs + 0.5f, t + cs + 0.5f)) {
                paint.setColor(even ? Color.rgb(207, 236, 252) : Color.rgb(196, 230, 250));
                c.drawRect(l, t, l + cs + 0.5f, t + cs + 0.5f, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                path.reset();
                path.moveTo(l + cs * 0.15f, t + cs * 0.55f); path.lineTo(l + cs * 0.55f, t + cs * 0.15f);
                path.lineTo(l + cs * 0.65f, t + cs * 0.15f); path.lineTo(l + cs * 0.15f, t + cs * 0.65f); path.close();
                c.drawPath(path, paint);
            }
            if (ch == '#') {   // 石头
                if (art.fill(c, "rock.webp", l, t, l + cs, t + cs)) return;
                paint.setColor(Color.argb(50, 0, 40, 80));
                rect.set(l + cs * 0.1f, t + cs * 0.62f, l + cs * 0.92f, t + cs * 0.95f);
                c.drawOval(rect, paint);
                rect.set(l + cs * 0.1f, t + cs * 0.14f, l + cs * 0.9f, t + cs * 0.9f);
                ol(cs * 0.04f);
                c.drawRoundRect(rect, cs * 0.34f, cs * 0.3f, paint);
                fill(Color.rgb(120, 144, 156));
                c.drawRoundRect(rect, cs * 0.34f, cs * 0.3f, paint);
                paint.setColor(Color.rgb(96, 120, 134));
                rect.set(l + cs * 0.1f, t + cs * 0.6f, l + cs * 0.9f, t + cs * 0.9f);
                c.drawRoundRect(rect, cs * 0.3f, cs * 0.2f, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(l + cs * 0.2f, t + cs * 0.2f, l + cs * 0.62f, t + cs * 0.5f);
                c.drawOval(rect, paint);
                paint.setColor(Color.WHITE);   // 石头上一点积雪
                rect.set(l + cs * 0.22f, t + cs * 0.1f, l + cs * 0.7f, t + cs * 0.3f);
                c.drawOval(rect, paint);
            } else if (ch == 'S') {   // 雪地
                if (art.fill(c, "snow.webp", l, t, l + cs, t + cs)) return;
                paint.setColor(Color.WHITE);
                rect.set(l + cs * 0.04f, t + cs * 0.04f, l + cs * 0.96f, t + cs * 0.96f);
                c.drawRoundRect(rect, cs * 0.3f, cs * 0.3f, paint);
                paint.setColor(Color.rgb(225, 236, 245));
                c.drawCircle(cx - cs * 0.18f, cy + cs * 0.1f, cs * 0.06f, paint);
                c.drawCircle(cx + cs * 0.2f, cy - cs * 0.14f, cs * 0.05f, paint);
                c.drawCircle(cx + cs * 0.1f, cy + cs * 0.22f, cs * 0.04f, paint);
            } else if (ch == 'O') {   // 冰窟窿（被冰块填平后变成有裂纹的冰）
                if (filled) {
                    if (art.fill(c, "crack.webp", l, t, l + cs, t + cs)) return;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(cs * 0.03f);
                    paint.setColor(Color.argb(150, 120, 170, 210));
                    c.drawLine(cx - cs * 0.25f, cy - cs * 0.1f, cx + cs * 0.05f, cy + cs * 0.05f, paint);
                    c.drawLine(cx + cs * 0.05f, cy + cs * 0.05f, cx + cs * 0.28f, cy - cs * 0.15f, paint);
                    c.drawLine(cx + cs * 0.05f, cy + cs * 0.05f, cx, cy + cs * 0.3f, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    if (!art.fill(c, "hole.webp", l, t, l + cs, t + cs)) {
                        paint.setColor(Color.rgb(236, 247, 255));
                        rect.set(l + cs * 0.06f, t + cs * 0.12f, l + cs * 0.94f, t + cs * 0.9f);
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(21, 101, 192));
                        rect.set(l + cs * 0.12f, t + cs * 0.18f, l + cs * 0.88f, t + cs * 0.84f);
                        c.drawOval(rect, paint);
                    }
                    float rp = (time * 0.6f + i * 0.37f) % 1f;   // 水波一圈圈散开
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(cs * 0.025f);
                    paint.setColor(Color.argb((int) (160 * (1 - rp)), 144, 202, 249));
                    float rw = cs * (0.08f + 0.26f * easeOutCubic(rp));
                    rect.set(cx - rw, cy - rw * 0.7f, cx + rw, cy + rw * 0.7f);
                    c.drawOval(rect, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (Logic.arrowDir(ch) >= 0) {   // 箭头冰
                int d = Logic.arrowDir(ch);
                if (art.has("arrow.webp")) {   // 插画：整块箭头冰转过去，轻轻一鼓一鼓
                    float pk = 1 + 0.03f * (float) Math.sin(time * 4);
                    c.save();
                    c.rotate(d * 90, cx, cy);
                    c.scale(pk, pk, cx, cy);
                    art.fill(c, "arrow.webp", l, t, l + cs, t + cs);
                    c.restore();
                    return;
                }
                paint.setColor(Color.rgb(144, 202, 249));
                rect.set(l + cs * 0.08f, t + cs * 0.08f, l + cs * 0.92f, t + cs * 0.92f);
                c.drawRoundRect(rect, cs * 0.2f, cs * 0.2f, paint);
                float nudge = (float) Math.sin(time * 4) * cs * 0.05f;
                c.save();
                c.translate(cx, cy);
                c.rotate(d * 90);
                c.translate(0, -nudge);
                paint.setColor(Color.rgb(13, 71, 161));
                path.reset();
                path.moveTo(0, -cs * 0.3f); path.lineTo(cs * 0.26f, -cs * 0.02f); path.lineTo(cs * 0.1f, -cs * 0.02f);
                path.lineTo(cs * 0.1f, cs * 0.28f); path.lineTo(-cs * 0.1f, cs * 0.28f); path.lineTo(-cs * 0.1f, -cs * 0.02f);
                path.lineTo(-cs * 0.26f, -cs * 0.02f); path.close();
                c.drawPath(path, paint);
                c.restore();
            } else if (ch == 'I') {
                drawIgloo(c, cx, cy);
            }
        }

        private void drawIgloo(Canvas c, float cx, float cy) {
            boolean open = Integer.bitCount(st.fish) == lg.fishPos.length && fishPending == 0;
            float sh = iglooBumpAt > 0 ? (float) Math.sin((time - iglooBumpAt) * 40) * (1 - clamp01((time - iglooBumpAt) / 0.4f)) * cs * 0.05f : 0;
            float k = 1;
            if (iglooOpenAt > 0) { float p = clamp01((time - iglooOpenAt) / 0.5f); k = 1 + 0.15f * (float) Math.sin(p * Math.PI); }
            c.save();
            c.translate(cx + sh, cy + cs * 0.3f);
            c.scale(k, k);
            paint.setColor(Color.argb(50, 0, 40, 80));
            rect.set(-cs * 0.46f, -cs * 0.06f, cs * 0.46f, cs * 0.12f);
            c.drawOval(rect, paint);
            float isc = cs * 1.06f / 230;   // 插画雪屋：256×256 的图，屋底在 y=236，宽约 230
            if (!art.fill(c, open ? "igloo_open.webp" : "igloo.webp", -128 * isc, cs * 0.02f - 236 * isc, 128 * isc, cs * 0.02f + 20 * isc)) {
            rect.set(-cs * 0.44f, -cs * 0.7f, cs * 0.44f, cs * 0.18f);
            ol(cs * 0.04f);
            c.drawArc(rect, 180, 180, true, paint);
            fill(Color.WHITE);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.rgb(225, 238, 248));
            rect.set(-cs * 0.44f, -cs * 0.4f, cs * 0.44f, cs * 0.18f);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(-cs * 0.2f, -cs * 0.48f, cs * 0.05f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cs * 0.02f);
            paint.setColor(Color.rgb(144, 202, 249));
            c.drawLine(-cs * 0.42f, -cs * 0.12f, cs * 0.42f, -cs * 0.12f, paint);
            c.drawLine(-cs * 0.33f, -cs * 0.3f, cs * 0.33f, -cs * 0.3f, paint);
            c.drawLine(-cs * 0.12f, -cs * 0.3f, -cs * 0.12f, -cs * 0.12f, paint);
            c.drawLine(cs * 0.2f, -cs * 0.3f, cs * 0.2f, -cs * 0.12f, paint);
            paint.setStyle(Paint.Style.FILL);
            // 门：没吃完鱼是暗的，吃完了亮起暖黄色
            paint.setColor(open ? Color.rgb(255, 213, 79) : Color.rgb(55, 71, 79));
            rect.set(-cs * 0.15f, -cs * 0.3f, cs * 0.15f, cs * 0.06f);
            c.drawArc(rect, 180, 180, true, paint);
            c.drawRect(-cs * 0.15f, -cs * 0.12f, cs * 0.15f, 0, paint);
            }
            if (open) {   // 小旗子
                float wv = (float) Math.sin(time * 6) * cs * 0.03f;
                paint.setColor(Color.rgb(96, 125, 139));
                c.drawRect(cs * 0.02f, -cs * 0.95f, cs * 0.045f, -cs * 0.6f, paint);
                paint.setColor(Color.rgb(239, 83, 80));
                path.reset();
                path.moveTo(cs * 0.045f, -cs * 0.95f); path.lineTo(cs * 0.26f, -cs * 0.87f + wv); path.lineTo(cs * 0.045f, -cs * 0.79f); path.close();
                c.drawPath(path, paint);
            } else {   // 还差几条鱼：小气泡
                int left = lg.fishPos.length - Integer.bitCount(st.fish & ~fishPending);
                if (mv != null && mv.fell) left = lg.fishPos.length - Integer.bitCount(st.fish);
                paint.setColor(Color.WHITE);
                c.drawCircle(cs * 0.36f, -cs * 0.78f, cs * 0.2f, paint);
                drawFish(c, cs * 0.3f, -cs * 0.78f, 0.45f, 255);
                text.setTextSize(cs * 0.17f);
                text.setColor(Color.rgb(21, 101, 192));
                c.drawText(String.valueOf(Math.max(0, left)), cs * 0.45f, -cs * 0.72f, text);
            }
            c.restore();
        }

        /** 描边笔：先用它画一遍深色描边，再填色。 */
        private void ol(float width) {
            paint.setColor(Toon.OUTLINE);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(width);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        private void fill(int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }

        private void drawFish(Canvas c, float x, float y, float k, int alpha) {
            float r = cs * 0.22f * k;
            if (art.center(c, "fish.webp", x + r * 0.075f, y, r * 2.6f, false, alpha)) return;
            path.reset();
            rect.set(x - r, y - r * 0.6f, x + r * 0.7f, y + r * 0.6f);
            path.addOval(rect, Path.Direction.CW);
            path.moveTo(x + r * 0.5f, y); path.lineTo(x + r * 1.15f, y - r * 0.55f); path.lineTo(x + r * 1.15f, y + r * 0.55f); path.close();
            ol(Math.max(2, r * 0.22f));
            paint.setAlpha(alpha);
            c.drawPath(path, paint);
            fill(Color.argb(alpha, 255, 112, 67));
            c.drawPath(path, paint);
            paint.setColor(Color.argb(alpha * 3 / 4, 216, 67, 21));   // 下面暗一点
            rect.set(x - r, y + r * 0.05f, x + r * 0.7f, y + r * 0.6f);
            c.drawArc(rect, 0, 180, false, paint);
            paint.setColor(Color.argb(alpha, 255, 204, 128));
            rect.set(x - r * 0.6f, y - r * 0.1f, x + r * 0.3f, y + r * 0.45f);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(alpha * 2 / 3, 255, 255, 255));   // 小高光
            rect.set(x - r * 0.25f, y - r * 0.48f, x + r * 0.3f, y - r * 0.3f);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(alpha, 255, 255, 255));
            c.drawCircle(x - r * 0.5f, y - r * 0.15f, r * 0.2f, paint);
            paint.setColor(Color.argb(alpha, 43, 29, 36));
            c.drawCircle(x - r * 0.52f, y - r * 0.15f, r * 0.11f, paint);
        }

        private void drawBlock(Canvas c, float x, float y, float k) {
            float r = cs * 0.42f * k;
            paint.setColor(Color.argb(60, 0, 40, 80));
            rect.set(x - r, y - r + cs * 0.08f, x + r, y + r + cs * 0.08f);
            c.drawRoundRect(rect, r * 0.25f, r * 0.25f, paint);
            float hb = r / 0.84f;   // 插画冰块占图的 8%~92%
            if (art.fill(c, "block.webp", x - hb, y - hb, x + hb, y + hb)) return;
            rect.set(x - r, y - r, x + r, y + r);
            ol(cs * 0.04f);
            c.drawRoundRect(rect, r * 0.25f, r * 0.25f, paint);
            fill(Color.rgb(129, 212, 250));
            c.drawRoundRect(rect, r * 0.25f, r * 0.25f, paint);
            paint.setColor(Color.rgb(79, 186, 236));
            rect.set(x - r, y + r * 0.35f, x + r, y + r);
            c.drawRoundRect(rect, r * 0.25f, r * 0.25f, paint);
            paint.setColor(Color.argb(210, 225, 245, 254));
            rect.set(x - r * 0.8f, y - r * 0.8f, x + r * 0.8f, y - r * 0.35f);
            c.drawRoundRect(rect, r * 0.2f, r * 0.2f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(cs * 0.03f);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawLine(x - r * 0.5f, y + r * 0.5f, x - r * 0.1f, y + r * 0.1f, paint);
            c.drawLine(x + r * 0.1f, y + r * 0.55f, x + r * 0.55f, y + r * 0.1f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            c.drawCircle(x - r * 0.62f, y - r * 0.6f, r * 0.09f, paint);
        }

        private static Critter makePenguin() {
            Critter p = Critter.chick();
            p.body = 0xFF5B86B8; p.belly = 0xFFFFFFFF; p.accent = 0xFFFFA000; p.inner = 0xFFFFB3A7;
            p.ears = Critter.EAR_NONE;
            p.rebuild();
            return p;
        }

        /** 小企鹅的动作跟着游戏走。 */
        private void updatePenguin(float dt) {
            int pose = Toon.IDLE;
            if (state == WIN || state == TITLE) pose = Toon.HAPPY;
            else if (state == PAUSE) pose = Toon.SLEEP;
            else if (winT >= 0) pose = Toon.HAPPY;
            else if (mv != null && mv.fell && fallAt > 0) pose = Toon.FALL;
            else if (mv != null && mvT < penT) pose = Toon.RUN;
            else if (baby && hintDir < 0 && idleT > 2.5f) pose = Toon.THINK;
            penguin.pose = pose;
            penguin.face = facing;
            // 左右滑用侧面，上下滑（朝镜头/背离）和掉进洞里用正面
            penguin.lookFront = state != PLAY || pose == Toon.FALL || (pose == Toon.RUN && (slideDir == 0 || slideDir == 2));
            penguin.update(dt);
            psqV += (-380 * psq - 15 * psqV) * dt;
            psq += psqV * dt;
            if (blinkAt > time + 8) blinkAt = time + 1.5f;   // time 归零过
            if (time > blinkAt + BLINK) blinkAt = time + (random.nextFloat() < 0.25f ? 0.2f : 2 + random.nextFloat() * 3.5f);   // 偶尔连眨两下
        }

        private void drawPenguin(Canvas c) {
            float x = gx + (vpx + 0.5f) * cs, y = gy + (vpy + 0.5f) * cs;
            float k = 1, rot = 0, alpha = 1;
            if (mv != null && mv.fell && fallAt > 0) {   // 掉进去：转着圈缩小
                float p = clamp01((time - fallAt) / 0.5f);
                k = 1 - easeInCubic(p);
                rot = 360 * easeInCubic(p);
            }
            if (popAt > 0 && time - popAt < 0.45f) k = easeOutBack(clamp01((time - popAt) / 0.45f));   // 弹回来
            if (winT >= 0) {   // 钻进雪屋
                float p = clamp01(winT / 0.5f);
                k = 1 - 0.7f * easeInCubic(p);
                alpha = 1 - easeInCubic(p);
                y += cs * 0.2f * p;
            }
            float tp = (time - tumbleAt) / 0.5f;
            if (tp >= 0 && tp < 1) {   // 停下来：身子晃两下（压扁回弹交给角色库的 land）
                float lean = tumbleDir == 1 ? 1 : tumbleDir == 3 ? -1 : 0;
                rot += (lean != 0 ? lean : 1) * 16 * (float) Math.sin(tp * Math.PI * 3) * (1 - tp);
            }
            float bp = (time - bumpAt) / 0.3f;
            float bx = 0, by = 0;
            if (bp >= 0 && bp < 1) {   // 撞墙：往那边顶一下
                float o = (float) Math.sin(bp * Math.PI) * cs * 0.12f;
                bx = Logic.DX[tumbleDir] * o; by = Logic.DY[tumbleDir] * o;
            }
            if (mv != null && mvT < penT) rot += facing * 8;   // 滑的时候身子往前倾
            if (k <= 0.01f || alpha <= 0.01f) return;
            float fx = x + bx, fy = y + by + cs * 0.38f;
            c.save();
            c.rotate(rot, fx, fy - cs * 0.4f);
            penguin.alpha = alpha;
            drawPeng(c, fx, fy, cs * 1.15f * k, alpha);
            penguin.alpha = 1;
            c.restore();
        }
        /** 插画企鹅的高度是角色库 size 的多少倍（让两种画法一样大）。 */
        private static final float PENG_H = 1.05f;

        private String pengSprite() {
            int p = penguin.pose;
            if (p == Toon.HAPPY) return "peng_happy.webp";
            if (p == Toon.SLEEP) return "peng_sleep.webp";
            if (p == Toon.THINK) return "peng_think.webp";
            if (p == Toon.RUN && !penguin.lookFront) return "peng_slide.webp";
            return "peng_idle.webp";
        }

        /** 画小企鹅：有插画就用插画（脚底在 (x, y)），否则交给角色库。 */
        private void drawPeng(Canvas c, float x, float y, float size, float a) {
            String n = pengSprite();
            if (!art.has(n)) { penguin.draw(c, x, y, size); return; }
            float h = size * PENG_H;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (55 * a), 20, 60, 110));
            rect.set(x - h * 0.26f, y - h * 0.03f, x + h * 0.26f, y + h * 0.03f);
            c.drawOval(rect, paint);
            float br = (float) Math.sin(time * 2.6f) * 0.012f;   // 轻轻呼吸
            boolean flip = n.equals("peng_slide.webp") && facing < 0;
            c.save();
            c.scale(1 + psq * 0.4f - br * 0.5f, 1 - psq * 0.4f + br, x, y);
            String key = n.substring(0, n.length() - 5);
            java.util.ArrayList<Art.Layer> ls = art.layers(key);
            if (ls == null) {
                art.bottom(c, n, x, y + h * 10 / 320f, h, flip, (int) (255 * a));
            } else {   // 分层：后面的翅膀 → 身体 → 眼睛（眨眼时换闭眼）→ 前面的翅膀
                if (flip) c.scale(-1, 1, x, y);
                float w = h * 256 / 320f, bottom = y + h * 10 / 320f;
                pengDst.set(x - w / 2, bottom - h, x + w / 2, bottom);
                float sx = w / 256, sy = h / 320;
                boolean shut = time >= blinkAt && time < blinkAt + BLINK;
                int al = (int) (255 * a);
                for (int z = -1; z <= 1; z++) {
                    if (z == 0) art.drawRot(c, key + "_base.webp", pengDst, 0, 0, 0, al);
                    for (Art.Layer l : ls) {
                        if (l.z != z) continue;
                        if (l.name.equals("eyes") && shut || l.name.equals("blink") && !shut) continue;
                        float ang = l.name.equals("wl") || l.name.equals("wr") ? wingAngle(key, l.name) : 0;
                        art.drawRot(c, key + "_" + l.name + ".webp", pengDst, ang, pengDst.left + l.px * sx, pengDst.top + l.py * sy, al);
                    }
                }
            }
            c.restore();
        }

        private static final float BLINK = 0.13f;

        /** 翅膀摆的角度（度）：站着轻轻晃，开心时用力挥，滑的时候后面那只扑扑扇，睡觉几乎不动。两边对称。 */
        private float wingAngle(String key, String wing) {
            float a;
            switch (key) {
                case "peng_happy": a = 16 * (float) Math.sin(time * 8); break;
                case "peng_slide": a = 9 * (float) Math.sin(time * 16); break;
                case "peng_sleep": a = 2.5f * (float) Math.sin(time * 1.6f); break;
                case "peng_think": a = 5 * (float) Math.sin(time * 2.4f); break;
                default: a = 6 * (float) Math.sin(time * 2.2f);
            }
            if (key.equals("peng_slide")) return a;   // 侧面两只翅膀都朝后，一起扇
            return wing.equals("wl") ? -a : a;
        }

        /** 宝宝模式：停 2.5 秒后，一串小脚印沿着下一步要滑的路线亮过去。 */
        private void drawHintPath(Canvas c) {
            if (!baby || state != PLAY || busy() || idleT < 2.5f) return;
            long key = st.key();
            if (key != hintKey) {
                hintKey = key;
                int[] sol = lg.solve(st, 300000);
                hintDir = sol == null ? -1 : sol[0];
                hintPath = hintDir < 0 ? null : lg.move(st, hintDir).path;
            }
            float a = easeOutCubic(clamp01((idleT - 2.5f) / 0.5f));
            if (hintDir < 0) {   // 走进死路了：提示按 OK 撤销
                float bob = (float) Math.abs(Math.sin(idleT * 3));
                text.setTextSize(44 + 6 * bob);
                text.setColor(Color.argb((int) (255 * a), 21, 101, 192));
                c.drawText("按 OK 退一步 ↩", W / 2, 840, text);
                return;
            }
            if (hintPath == null || hintPath.length < 2) return;
            int L = hintPath.length - 1;
            float ph = ((idleT - 2.5f) * 0.7f) % 1.3f;
            float u = easeInOutCubic(clamp01(ph)) * L;
            for (int i = 1; i <= L; i++) {
                float x = cellX(hintPath[i]), y = cellY(hintPath[i]);
                float on = clamp01((u - i + 1) * 1.5f);
                paint.setColor(Color.argb((int) (a * (60 + 150 * on)), 255, 255, 255));
                c.drawCircle(x, y, cs * (0.08f + 0.06f * on), paint);
            }
            // 企鹅旁边一个大箭头，朝下一步方向一下一下地推
            float px = cellX(st.p), py = cellY(st.p);
            float nudge = easeOutCubic((idleT * 1.5f) % 1f) * cs * 0.2f;
            c.save();
            c.translate(px + Logic.DX[hintDir] * (cs * 0.55f + nudge), py + Logic.DY[hintDir] * (cs * 0.55f + nudge));
            c.rotate(hintDir * 90);
            paint.setColor(Color.argb((int) (230 * a), 255, 167, 38));
            path.reset();
            path.moveTo(0, -cs * 0.3f); path.lineTo(cs * 0.24f, 0); path.lineTo(cs * 0.09f, 0); path.lineTo(cs * 0.09f, cs * 0.2f);
            path.lineTo(-cs * 0.09f, cs * 0.2f); path.lineTo(-cs * 0.09f, 0); path.lineTo(-cs * 0.24f, 0); path.close();
            c.drawPath(path, paint);
            c.restore();
        }

        /** HUD 胶囊宽度：按最长的样子算，数字变了也不晃。 */
        private float pw(String longest) {
            ui.text.setTextSize(36);
            return ui.text.measureText(longest) + 64 + 4 + 30;
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float y = 24;
            ui.pill(c, 30, y, pw("第 88 关"), "🚩", "第 " + (level + 1) + " 关", 0xFF4FA3D9, 0);
            int got = Integer.bitCount(st.fish & ~fishPending);
            float wf = pw("8/8");
            ui.pill(c, W / 2 - wf / 2, y, wf, "🐟", got + "/" + lg.fishPos.length, 0xFFFF8A3D, fishPulse);
            float wb = pw("步数 888  最少 88");
            ui.pill(c, W - 30 - wb, y, wb, "👣", "步数 " + moves() + "  最少 " + par, 0xFF7E8CE0, movePulse);
            if (baby) ui.pill(c, 30, y + 76, pw("宝宝模式"), "👶", "宝宝模式", 0xFFFF7FAA, 0);
            ui.label(c, "方向键 滑　OK 退一步", W / 2, 884, 28, 0xFF15488C, Color.WHITE, Paint.Align.CENTER);
        }

        // ------------------------------------------------------------ 卡片

        private static final int CARD_INK = 0xFF6D5A63;

        /** 卡片里需要按虚拟坐标直接画的东西（关卡格子、小鱼、图标）：套一层 1600×900 的变换。 */
        private void virt(Canvas c) {
            c.save();
            c.translate(ui.ox, ui.oy);
            c.scale(ui.s, ui.s);
        }

        private void cardButton(Canvas c, float y, String str) {
            ui.text.setTextSize(38);
            float bw = Math.max(300, ui.text.measureText(str) + 90);
            float hk = 1 + 0.03f * (float) Math.sin(time * 4);
            c.save();
            c.scale(hk, hk, ui.X(W / 2), ui.Y(y));
            ui.button(c, W / 2, y, bw, 80, str, 0xFF4CAF50, 1);
            c.restore();
        }

        private void drawCard(Canvas c) {
            float cw = 1080, ch = 660, cx = W / 2;
            int accent = state == WIN ? 0xFFFFCA28 : 0xFF4FA3D9;
            ui.beginCard(c, cardT * 0.38f, cw, ch, accent);
            float top = H / 2 - ch / 2;
            String mu = "▲ 音乐 " + (musicOn ? "开" : "关"), so = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "冰上滑滑", cx, top + 104, 78, 0xFF1E88E5);
                drawPeng(c, ui.X(cx - 310), ui.Y(top + 125), 100 * ui.s, 1);   // 标题两边：小企鹅和小鱼
                float sv = cs; cs = 70;
                virt(c);
                drawFish(c, cx + 300, top + 80 + (float) Math.sin(time * 3) * 5, 1.2f, 255);
                drawLevelGrid(c, cx, top + 150, cw - 120);
                c.restore();
                cs = sv;
                cardButton(c, top + ch - 140, "OK 开始");
                ui.hints(c, top + ch - 50, "◀ ▶ 选关", mu, so);
            } else if (state == PAUSE) {
                ui.title(c, "休息一下", cx, top + 110, 74, 0xFF1E88E5);
                drawMenu(c, cx, top + 300);
                drawPeng(c, ui.X(cx + 420), ui.Y(top + 140), 90 * ui.s, 1);
                ui.hints(c, top + ch - 50, "◀ ▶ 选择", "OK 确定", mu, so, "再按返回 退出");
            } else {
                ui.title(c, level + 1 < nLevels ? "真棒！" : "全部通关啦！", cx, top + 110, 80, 0xFFFF7043);
                ui.stars(c, cx, top + 235, winStars, 3, cardAge);
                drawPeng(c, ui.X(cx - 380), ui.Y(top + 300), 140 * ui.s, 1);
                float sv = cs; cs = 90;
                virt(c);
                drawFish(c, cx + 380, top + 250 + (float) Math.sin(time * 3) * 6, 1.3f, 255);
                c.restore();
                cs = sv;
                ui.center(c, "步数 " + moves() + "　最少 " + par + (newBest ? "　新纪录！" : ""), cx, top + 380, 40, Toon.OUTLINE);
                cardButton(c, top + ch - 140, level + 1 < nLevels ? "OK 下一关" : "OK 回到第一关");
                ui.hints(c, top + ch - 50, mu, so);
            }
            ui.endCard(c);
        }

        private void drawLevelGrid(Canvas c, float cx, float top, float width) {
            int cols = nLevels <= 12 ? 6 : nLevels <= 24 ? 8 : 10;
            int rows = (nLevels + cols - 1) / cols;
            float tw = Math.min(width / cols, 112), th = Math.min(tw * 0.95f, 270f / rows);
            float left = cx - tw * cols / 2;
            float sx = left + (level % cols) * tw, sy = top + (level / cols) * th;
            if (selX < 0) { selX = sx; selY = sy; }
            selX += (sx - selX) * 0.25f; selY += (sy - selY) * 0.25f;   // 选框缓动滑过去
            for (int i = 0; i < nLevels; i++) {
                float x = left + (i % cols) * tw, y = top + (i / cols) * th;
                paint.setColor(i <= unlocked ? 0xFFF3ECE8 : 0xFFE6DFDB);
                rect.set(x + 6, y + 6, x + tw - 6, y + th - 6);
                c.drawRoundRect(rect, 18, 18, paint);
            }
            rect.set(selX + 3, selY + 3, selX + tw - 3, selY + th - 3);
            ol(7);
            c.drawRoundRect(rect, 22, 22, paint);
            fill(0xFF4FA3D9);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            rect.set(selX + 14, selY + 10, selX + tw - 14, selY + 18);
            c.drawRoundRect(rect, 4, 4, paint);
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < nLevels; i++) {
                float x = left + (i % cols) * tw, y = top + (i / cols) * th;
                boolean open = i <= unlocked, sel = i == level;
                if (open) {
                    text.setColor(sel ? Color.WHITE : Toon.OUTLINE);
                    text.setTextSize(th * 0.38f);
                    c.drawText(String.valueOf(i + 1), x + tw / 2, y + th * 0.52f, text);
                    int st = prefs.getInt("stars" + i + sfx_, 0);
                    for (int j = 0; j < 3; j++)
                        drawStar(c, x + tw / 2 + (j - 1) * th * 0.2f, y + th * 0.76f, th * 0.085f,
                                j < st ? Color.rgb(255, 200, 40) : (sel ? Color.argb(110, 255, 255, 255) : Color.argb(60, 59, 42, 47)));
                } else {
                    text.setTextSize(th * 0.34f);
                    text.setColor(Toon.OUTLINE);
                    c.drawText("🔒", x + tw / 2, y + th * 0.62f, text);
                }
            }
        }

        /** 暂停菜单：继续 / 重玩 / 选关 三个大图标按钮，黄色高亮缓动滑动。 */
        private void drawMenu(Canvas c, float cx, float cy) {
            float iw = 220, gap = 260;
            float tx = cx + (menuSel - 1) * gap;
            if (selX < 0) selX = tx;
            selX += (tx - selX) * 0.25f;
            for (int i = 0; i < 3; i++) {
                float x = cx + (i - 1) * gap;
                ui.p.setColor(0xFFF3ECE8);
                ui.rf.set(ui.X(x - iw / 2), ui.Y(cy - 90), ui.X(x + iw / 2), ui.Y(cy + 90));
                c.drawRoundRect(ui.rf, 40 * ui.s, 40 * ui.s, ui.p);
            }
            ui.panel(c, selX - iw / 2, cy - 90, selX + iw / 2, cy + 90, 40, 0xFFFFCA28);
            String[] lab = {"继续", "重玩", "选关"};
            for (int i = 0; i < 3; i++) {
                float x = cx + (i - 1) * gap;
                int col = i == menuSel ? Toon.OUTLINE : CARD_INK;
                virt(c);
                drawIcon(c, i, x, cy - 22, 40, col);
                c.restore();
                ui.center(c, lab[i], x, cy + 66, 36, col);
            }
        }

        private void drawIcon(Canvas c, int kind, float x, float y, float r, int col) {
            paint.setColor(col);
            if (kind == 0) {   // 播放三角
                path.reset();
                path.moveTo(x - r * 0.6f, y - r * 0.8f); path.lineTo(x + r * 0.85f, y); path.lineTo(x - r * 0.6f, y + r * 0.8f); path.close();
                c.drawPath(path, paint);
            } else if (kind == 1) {   // 转圈箭头
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(r * 0.28f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                rect.set(x - r * 0.75f, y - r * 0.75f, x + r * 0.75f, y + r * 0.75f);
                c.drawArc(rect, -60, 290, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeCap(Paint.Cap.BUTT);
                float ax = x + r * 0.75f * (float) Math.cos(Math.toRadians(-60)), ay = y + r * 0.75f * (float) Math.sin(Math.toRadians(-60));
                path.reset();
                path.moveTo(ax + r * 0.4f, ay - r * 0.05f); path.lineTo(ax - r * 0.25f, ay - r * 0.45f); path.lineTo(ax - r * 0.1f, ay + r * 0.35f); path.close();
                c.drawPath(path, paint);
            } else {   // 四个小方块
                float q = r * 0.42f;
                for (int i = 0; i < 4; i++) {
                    float ox = (i % 2 == 0 ? -1 : 1) * q * 1.15f, oy = (i < 2 ? -1 : 1) * q * 1.15f;
                    rect.set(x + ox - q, y + oy - q, x + ox + q, y + oy + q);
                    c.drawRoundRect(rect, q * 0.35f, q * 0.35f, paint);
                }
            }
        }
    }
}
