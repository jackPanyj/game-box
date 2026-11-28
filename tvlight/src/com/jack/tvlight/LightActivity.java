package com.jack.tvlight;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;

/**
 * 反射光线：小台灯射出一道光，转动镜子、分光棱镜，搬动能挪的镜子和彩色玻璃片，让光照亮所有水晶。
 * 白水晶被什么颜色的光照到都亮；彩色水晶要同样颜色的光（光穿过彩色玻璃片就变成那个颜色）。
 * 方向键移动光标；OK：在带“转圈”标记的零件上 = 转 90 度；在带“四个箭头”标记的零件上 = 拿起来，
 * 再用方向键挪，OK 放下（只能放在空地上）。拿着的时候按返回 = 放回原处。
 * 返回 / B / Start 暂停：继续、重玩、选关；暂停卡片上再按返回退出。
 * 宝宝模式（KidCare.baby()）：只有前 12 个简单关，停一会儿会有小手示范下一步动哪个零件，进度单独记。
 */
public class LightActivity extends Activity {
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
        static final int MIRROR = 0, SPLIT = 1, FILTER = 2;
        final int w, h;
        final char[] t;                       // '.' 空地  '#' 石墙  '^>v<' 台灯  'o' 白水晶  '1' 红 '2' 绿 '3' 蓝水晶
        final int[] ptype, pcolor, pos0, ori0;
        final boolean[] pmov;
        final int[] gemPos, gemCol;
        final int all;

        /**
         * 零件字符：A/D 可转的镜子（/ 或 \），E/F 可转的分光棱镜，M/N 能搬的镜子（方向固定），
         * R/G/U 固定的红/绿/蓝玻璃片，r/g/u 能搬的玻璃片。
         */
        Logic(String[] rows) {
            h = rows.length; w = rows[0].length();
            t = new char[w * h];
            ArrayList<int[]> ps = new ArrayList<>();
            ArrayList<Integer> gp = new ArrayList<>(), gc = new ArrayList<>();
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    char ch = rows[y].charAt(x);
                    int i = y * w + x;
                    int[] p = null;   // {类型, 颜色, 能搬, 方向}
                    switch (ch) {
                        case 'A': p = new int[]{MIRROR, 0, 0, 0}; break;
                        case 'D': p = new int[]{MIRROR, 0, 0, 1}; break;
                        case 'E': p = new int[]{SPLIT, 0, 0, 0}; break;
                        case 'F': p = new int[]{SPLIT, 0, 0, 1}; break;
                        case 'M': p = new int[]{MIRROR, 0, 1, 0}; break;
                        case 'N': p = new int[]{MIRROR, 0, 1, 1}; break;
                        case 'R': p = new int[]{FILTER, 1, 0, 0}; break;
                        case 'G': p = new int[]{FILTER, 2, 0, 0}; break;
                        case 'U': p = new int[]{FILTER, 3, 0, 0}; break;
                        case 'r': p = new int[]{FILTER, 1, 1, 0}; break;
                        case 'g': p = new int[]{FILTER, 2, 1, 0}; break;
                        case 'u': p = new int[]{FILTER, 3, 1, 0}; break;
                    }
                    if (p != null) { ps.add(new int[]{p[0], p[1], p[2], p[3], i}); ch = '.'; }
                    if (ch == 'o' || (ch >= '1' && ch <= '3')) { gp.add(i); gc.add(ch == 'o' ? 0 : ch - '0'); }
                    t[i] = ch;
                }
            int n = ps.size();
            ptype = new int[n]; pcolor = new int[n]; pos0 = new int[n]; ori0 = new int[n]; pmov = new boolean[n];
            for (int i = 0; i < n; i++) {
                int[] p = ps.get(i);
                ptype[i] = p[0]; pcolor[i] = p[1]; pmov[i] = p[2] == 1; ori0[i] = p[3]; pos0[i] = p[4];
            }
            gemPos = new int[gp.size()]; gemCol = new int[gp.size()];
            for (int i = 0; i < gemPos.length; i++) { gemPos[i] = gp.get(i); gemCol[i] = gc.get(i); }
            all = (1 << gemPos.length) - 1;
        }

        int pieces() { return ptype.length; }
        boolean rotatable(int p) { return !pmov[p] && ptype[p] != FILTER; }
        static int lampDir(char c) { return c == '^' ? 0 : c == '>' ? 1 : c == 'v' ? 2 : c == '<' ? 3 : -1; }
        static int reflect(int d, int o) { return o == 0 ? d ^ 1 : 3 - d; }
        int nb(int cell, int d) {
            int x = cell % w + DX[d], y = cell / w + DY[d];
            return x < 0 || y < 0 || x >= w || y >= h ? -1 : y * w + x;
        }
        boolean floorFree(int cell, int[] pos, int except) {
            if (t[cell] != '.') return false;
            for (int i = 0; i < pos.length; i++) if (i != except && pos[i] == cell) return false;
            return true;
        }

        /** 光线的线段：从格子 cell 中心朝 d 方向，len = 2 到下一格中心，1 = 只到格子边上；dist = 离台灯第几段。 */
        static final class Segs {
            int n;
            int[] cell = new int[256], d = new int[256], col = new int[256], len = new int[256], dist = new int[256];
            final int[] gemDist = new int[16];
            int maxDist;
            void add(int c, int dd, int cl, int l, int ds) {
                if (n == cell.length) {
                    cell = java.util.Arrays.copyOf(cell, n * 2); d = java.util.Arrays.copyOf(d, n * 2); col = java.util.Arrays.copyOf(col, n * 2);
                    len = java.util.Arrays.copyOf(len, n * 2); dist = java.util.Arrays.copyOf(dist, n * 2);
                }
                cell[n] = c; d[n] = dd; col[n] = cl; len[n] = l; dist[n] = ds; n++;
                if (ds > maxDist) maxDist = ds;
            }
            long key(int i) { return ((((long) cell[i] * 4 + d[i]) * 4 + col[i]) * 4 + len[i]) * 1024 + dist[i]; }
        }

        private int[] qc = new int[64], qd = new int[64], qcol = new int[64], qdist = new int[64];
        private boolean[] seen;
        private int[] at;

        /**
         * 沿着光走一遍。skip = 正拿在手上的零件（不挡光）；ori 里 -1 表示“还没决定方向”（求解时用）。
         * 返回照亮的水晶（按位）；碰到没决定方向的零件就返回 -(零件号 + 1)。
         */
        int trace(int[] pos, int[] ori, int skip, Segs out) {
            if (seen == null) { seen = new boolean[w * h * 16]; at = new int[w * h]; }
            java.util.Arrays.fill(seen, false);
            java.util.Arrays.fill(at, -1);
            for (int i = 0; i < pos.length; i++) if (i != skip) at[pos[i]] = i;
            if (out != null) { out.n = 0; out.maxDist = 0; java.util.Arrays.fill(out.gemDist, 9999); }
            int head = 0, tail = 0, lit = 0;
            for (int i = 0; i < t.length; i++) {
                int ld = lampDir(t[i]);
                if (ld >= 0) { qc[tail] = i; qd[tail] = ld; qcol[tail] = 0; qdist[tail] = 0; tail++; }
            }
            while (head < tail) {
                int c = qc[head], d = qd[head], col = qcol[head], dist = qdist[head];
                head++;
                int sk = (c * 4 + d) * 4 + col;
                if (seen[sk]) continue;
                seen[sk] = true;
                int nx = nb(c, d);
                if (nx < 0 || t[nx] == '#' || lampDir(t[nx]) >= 0) { if (out != null) out.add(c, d, col, 1, dist); continue; }
                if (out != null) out.add(c, d, col, 2, dist);
                for (int k = 0; k < gemPos.length; k++)
                    if (gemPos[k] == nx && (gemCol[k] == 0 || gemCol[k] == col)) {
                        lit |= 1 << k;
                        if (out != null && dist + 1 < out.gemDist[k]) out.gemDist[k] = dist + 1;
                    }
                int p = at[nx];
                if (tail + 2 >= qc.length) {
                    qc = java.util.Arrays.copyOf(qc, qc.length * 2); qd = java.util.Arrays.copyOf(qd, qd.length * 2);
                    qcol = java.util.Arrays.copyOf(qcol, qcol.length * 2); qdist = java.util.Arrays.copyOf(qdist, qdist.length * 2);
                }
                if (p < 0) { qc[tail] = nx; qd[tail] = d; qcol[tail] = col; qdist[tail] = dist + 1; tail++; continue; }
                if (ptype[p] == FILTER) { qc[tail] = nx; qd[tail] = d; qcol[tail] = pcolor[p]; qdist[tail] = dist + 1; tail++; continue; }
                if (ori[p] < 0) return -(p + 1);
                int rd = reflect(d, ori[p]);
                qc[tail] = nx; qd[tail] = rd; qcol[tail] = col; qdist[tail] = dist + 1; tail++;
                if (ptype[p] == SPLIT) { qc[tail] = nx; qd[tail] = d; qcol[tail] = col; qdist[tail] = dist + 1; tail++; }
            }
            return lit;
        }

        // ---------------- 求解：找改动最少的过关摆法（转一下 = 1，把能搬的零件挪个地方 = 1）

        private int bestCost;
        int[] bestPos, bestOri;
        private int[] curPos, curOri, wPos, wOri, movIdx, empty;

        /** 返回最少步数，bestPos / bestOri 是对应的摆法；无解返回 -1。 */
        int solve(int[] pos, int[] ori, int maxCost) {
            curPos = pos.clone(); curOri = ori.clone();
            wPos = pos.clone(); wOri = ori.clone();
            int nm = 0;
            for (int i = 0; i < pieces(); i++) if (pmov[i]) nm++;
            movIdx = new int[nm];
            nm = 0;
            for (int i = 0; i < pieces(); i++) if (pmov[i]) movIdx[nm++] = i;
            int ne = 0;
            int[] tmp = new int[w * h];
            for (int c = 0; c < w * h; c++) {
                if (t[c] != '.') continue;
                boolean fixedThere = false;
                for (int i = 0; i < pieces(); i++) if (!pmov[i] && pos[i] == c) fixedThere = true;
                if (!fixedThere) tmp[ne++] = c;
            }
            empty = java.util.Arrays.copyOf(tmp, ne);
            for (int i = 0; i < pieces(); i++) if (rotatable(i)) wOri[i] = -1;
            bestCost = maxCost + 1;
            bestPos = null; bestOri = null;
            place(0, 0);
            return bestPos == null ? -1 : bestCost;
        }

        private void place(int k, int cost) {
            if (cost >= bestCost) return;
            if (k == movIdx.length) { rot(cost); return; }
            int p = movIdx[k];
            // 先试不动
            wPos[p] = curPos[p];
            if (unique(k)) place(k + 1, cost);
            for (int c : empty) {
                if (c == curPos[p]) continue;
                wPos[p] = c;
                if (unique(k)) place(k + 1, cost + 1);
            }
            wPos[p] = curPos[p];
        }

        private boolean unique(int k) {
            int p = movIdx[k];
            for (int j = 0; j < k; j++) if (wPos[movIdx[j]] == wPos[p]) return false;
            for (int j = k + 1; j < movIdx.length; j++) if (curPos[movIdx[j]] == wPos[p] && j > k) { /* 后面的还没摆，会自己避开 */ }
            return true;
        }

        private void rot(int cost) {
            if (cost >= bestCost) return;
            // 后面还没摆的能搬零件不会和前面的重叠（unique 检查过），这里检查一下所有能搬的互不重叠
            int r = trace(wPos, wOri, -1, null);
            if (r < 0) {
                int p = -r - 1;
                int c0 = curOri[p];
                wOri[p] = c0; rot(cost);
                wOri[p] = 1 - c0; rot(cost + 1);
                wOri[p] = -1;
                return;
            }
            if (r == all) {
                bestCost = cost;
                bestPos = wPos.clone();
                bestOri = wOri.clone();
                for (int i = 0; i < bestOri.length; i++) if (bestOri[i] < 0) bestOri[i] = curOri[i];
            }
        }
    }

    // ================================================================ 画面

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3;
        private static final int BABY_N = 12;
        private static final int[] BEAM = {Color.rgb(255, 241, 150), Color.rgb(255, 82, 82), Color.rgb(105, 240, 120), Color.rgb(64, 170, 255)};
        private static final int[] GEM = {Color.rgb(224, 247, 250), Color.rgb(255, 82, 82), Color.rgb(105, 220, 120), Color.rgb(64, 160, 255)};

        // 关卡：. 空地 # 石墙 ^>v< 台灯 o 白水晶 1/2/3 红绿蓝水晶 A/D 可转镜子 E/F 可转分光棱镜 M/N 能搬的镜子
        //       R/G/U 固定玻璃片 r/g/u 能搬的玻璃片。PAR = 求解器算出来的最少步数。
        private static final String[][] MAPS = {
                {".....", ".....", "..D.o", "..^.."},
                {"......", "...D.<", "...A.o", "......"},
                {".oo.AD", "....A<", "......", "......"},
                {"...v..", ".D..o.", ".AoD..", "......", ".....#"},
                {".DA....", ".......", "..E.o.o", ".......", ".^.#..."},
                {".......", ".AD..A.", ".oE..Ao", "..o..#.", "..^...."},
                {".......", "..D....", ".#o....", "#.o.A.<", "N......"},
                {".......", ".......", "..3.A#.", ">o.UD..", ".......", "...#D.."},
                {".....#.", "Do.D...", "...Ao.<", ".......", "E..2...", "..g...."},
                {"#.......", "A.......", "..#...Do", ".....DEA", ".o...Do.", "......^."},
                {"........", "#.......", ">A.M#...", "....Eo.o", ".A.D....", "....o.D."},
                {"..v.....", "F.D.....", "AR..1A..", "1..1.D..", "...#....", ".A.....#"},
                {"........", "##D.1...", "D.D.....", "oD......", "E..oA...", ".r..^..."},
                {".....v..", "...D.oE.", "..o..ED.", ".DA.oD..", "...o.D..", "........", "..#..#.."},
                {".....D.A.", ".#.....o.", ">.A...N..", "...oRD...", "..A....E1", "...#...1."},
                {".A.....AA", "1....2.F.", "....g.D.D", "#.....22.", "........r", "..#...A.<", "...#....."},
                {".o.o.E...", ".........", ".D..#.#..", "...#.AoA.", "..D...DE.", ".......A<", "...o.GD.."},
                {".M......#", ".N.......", "....#.oD.", "#..D.oF..", "..D......", ".DD....o.", ".^.....o."},
                {"..v.......", "u.o.......", "ooF#.#..A.", ".DD.#.....", ".A..oA....", "#...DF....", "....3....."},
                {".....v....", ".D...D.#..", ".o........", "..DEoA....", ".AD..EG2..", ".#.o......", "#..o.R.A.."},
                {"u.........", "....#.....", ">.A....F.3", "..A.oA....", "...D.D..#.", ".D#.3.3F3.", "..N......."},
                {"....ov....", "...DoD....", "#..o..o...", "...AFA....", "D..#.RFG.2", "....#AD...", "..D......."},
                {"...#......", ".2.##.....", "N.D..DA...", ".EDo..o...", "...AoDo.D.", "g.....Fo..", "......^..."},
                {"...o.#....", "......3R1.", ".o.E.3..M.", "..DD......", ">ED.DDD...", ".A.3D#.u.#", ".........."},
        };
        private static final int[] PAR = {1, 2, 2, 3, 3, 4, 3, 2, 4, 4, 5, 5, 6, 6, 6, 7, 7, 7, 8, 8, 9, 8, 10, 11};

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int nLevels = baby ? Math.min(BABY_N, MAPS.length) : MAPS.length;

        private Logic lg;
        private int[] pos, ori;
        private int par, moves;
        private int curX, curY, held = -1, heldFrom;
        private float cx_, cy_;
        // 零件动画：显示角度（转动时 easeOutBack 追上去）、显示位置（搬动时缓动追上去）、拿起来的高度
        private float[] angFrom, angTo, angAt, px_, py_;
        private float lift, bumpAt = -9;
        private int bumpDx, bumpDy;
        // 光线
        private final Logic.Segs segs = new Logic.Segs(), oldSegs = new Logic.Segs();
        private boolean[] oldGone = new boolean[256];
        private int litMask;
        private float growFrom, growAt, growDur, fadeAt = -9;
        private float[] gemLitAt;
        private boolean[] gemShown;
        private float winT = -1;
        // 提示（宝宝模式）
        private long hintFor = -1;
        private int hintPiece = -1, hintTarget = -1;
        private boolean hintRotate;

        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final float[] dustX = new float[40], dustY = new float[40], dustP = new float[40];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beam = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path star = new Path(), path = new Path(), gem = new Path();
        private final RadialGradient glow;
        private final RadialGradient[] gemGlow = new RadialGradient[4];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame;
        private int state = TITLE, level, unlocked, menuSel, winStars;
        private float time, cardT, cardAge, idleT, movePulse, gemPulse, selX = -1, selY;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("light", Context.MODE_PRIVATE);
            unlocked = Math.min(nLevels - 1, prefs.getInt("unlocked" + sfx_, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sfx_, 0));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            beam.setStyle(Paint.Style.STROKE);
            beam.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            gem.moveTo(0, -1); gem.lineTo(0.75f, -0.35f); gem.lineTo(0, 1); gem.lineTo(-0.75f, -0.35f); gem.close();   // 单位水晶
            glow = new RadialGradient(0, 0, 1, new int[]{Color.argb(170, 255, 255, 255), Color.argb(60, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                    new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP);
            for (int i = 0; i < 4; i++) {
                int gc = GEM[i];
                gemGlow[i] = new RadialGradient(0, 0, 1, new int[]{Color.argb(190, Color.red(gc), Color.green(gc), Color.blue(gc)),
                        Color.argb(70, Color.red(gc), Color.green(gc), Color.blue(gc)), Color.argb(0, Color.red(gc), Color.green(gc), Color.blue(gc))},
                        new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP);
            }
            for (int i = 0; i < dustX.length; i++) { dustX[i] = random.nextFloat() * W; dustY[i] = random.nextFloat() * H; dustP[i] = random.nextFloat() * 6.28f; }
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            lg = new Logic(MAPS[lv]);
            par = PAR[lv];
            pos = lg.pos0.clone(); ori = lg.ori0.clone();
            int n = lg.pieces();
            angFrom = new float[n]; angTo = new float[n]; angAt = new float[n]; px_ = new float[n]; py_ = new float[n];
            for (int i = 0; i < n; i++) {
                angFrom[i] = angTo[i] = ori[i] == 0 ? -45 : 45;
                angAt[i] = -9;
                px_[i] = pos[i] % lg.w; py_[i] = pos[i] / lg.w;
            }
            gemLitAt = new float[lg.gemPos.length];
            gemShown = new boolean[lg.gemPos.length];
            java.util.Arrays.fill(gemLitAt, -9);
            moves = 0; held = -1; lift = 0;
            curX = lg.w / 2; curY = lg.h / 2;
            // 光标先放在第一个能动的零件上
            for (int i = 0; i < n; i++) if (lg.rotatable(i) || lg.pmov[i]) { curX = pos[i] % lg.w; curY = pos[i] / lg.w; break; }
            cx_ = curX; cy_ = curY;
            winT = -1; newBest = false; hintFor = -1;
            oldSegs.n = 0;
            litMask = lg.trace(pos, ori, -1, segs);
            growFrom = 0; growAt = time; growDur = 0.4f + 0.04f * segs.maxDist;
            bits.clear(); pops.clear();
        }

        /** 摆法变了：重新走一遍光，从变化的地方开始带缓动地长出去。 */
        private void retrace() {
            float shown = shownDist();   // 先记下旧光线已经长到哪儿了
            oldSegs.n = 0;
            for (int i = 0; i < segs.n; i++) oldSegs.add(segs.cell[i], segs.d[i], segs.col[i], segs.len[i], segs.dist[i]);
            int skip = held >= 0 && !lg.floorFree(pos[held], pos, held) ? held : -1;
            litMask = lg.trace(pos, ori, skip, segs);
            HashSet<Long> oldK = new HashSet<>(), newK = new HashSet<>();
            for (int i = 0; i < oldSegs.n; i++) oldK.add(oldSegs.key(i));
            for (int i = 0; i < segs.n; i++) newK.add(segs.key(i));
            int d0 = 9999;
            for (int i = 0; i < segs.n; i++) if (!oldK.contains(segs.key(i))) d0 = Math.min(d0, segs.dist[i]);
            if (oldGone.length < oldSegs.n) oldGone = new boolean[oldSegs.n * 2];
            boolean anyGone = false;
            for (int i = 0; i < oldSegs.n; i++) { oldGone[i] = !newK.contains(oldSegs.key(i)); anyGone |= oldGone[i]; }
            if (d0 < 9999) {
                growFrom = Math.min(d0, shown);
                growAt = time;
                growDur = 0.25f + 0.045f * Math.max(1, segs.maxDist + 1 - growFrom);
            }
            if (anyGone) fadeAt = time;
            hintFor = -1;
        }

        private float shownDist() {
            float p = clamp01((time - growAt) / growDur);
            return growFrom + (segs.maxDist + 1 - growFrom) * easeOutCubic(p);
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

        private int pieceAt(int cell) {
            for (int i = 0; i < pos.length; i++) if (i != held && pos[i] == cell) return i;
            return -1;
        }

        private void action() {
            int cell = curY * lg.w + curX;
            if (held >= 0) {   // 放下
                if (cell == heldFrom || lg.floorFree(cell, pos, held)) {
                    if (cell != heldFrom) { moves++; movePulse = 1; }
                    held = -1;
                    sound(Sfx.DROP);
                    retrace();
                } else { bump(0, 0); }
                return;
            }
            int p = pieceAt(cell);
            if (p < 0) { bump(0, 0); return; }
            if (lg.rotatable(p)) {
                ori[p] = 1 - ori[p];
                float cur = curAngle(p);
                angFrom[p] = cur; angTo[p] = angTo[p] + 90; angAt[p] = time;
                moves++; movePulse = 1;
                sound(Sfx.ROT);
                retrace();
            } else if (lg.pmov[p]) {
                held = p; heldFrom = cell;
                sound(Sfx.LIFT);
                retrace();
            } else bump(0, 0);
        }

        private void bump(int dx, int dy) { bumpAt = time; bumpDx = dx; bumpDy = dy; sound(Sfx.BUMP); }

        private float curAngle(int p) {
            float q = clamp01((time - angAt[p]) / 0.4f);
            return angFrom[p] + (angTo[p] - angFrom[p]) * easeOutBack(q);
        }

        private void win() {
            winStars = moves <= par ? 3 : moves <= par + 2 ? 2 : 1;
            int old = prefs.getInt("stars" + level + sfx_, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (winStars > old) e.putInt("stars" + level + sfx_, winStars);
            int bm = prefs.getInt("best" + level + sfx_, 0);
            if (bm == 0 || moves < bm) { e.putInt("best" + level + sfx_, moves); newBest = bm != 0; }
            if (level + 1 > unlocked && level + 1 < nLevels) { unlocked = level + 1; e.putInt("unlocked" + sfx_, unlocked); }
            e.apply();
            setState(WIN);
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { cancelHold(); setState(PAUSE); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void cancelHold() {
            if (held < 0) return;
            pos[held] = heldFrom;
            curX = heldFrom % lg.w; curY = heldFrom / lg.w;
            held = -1;
            retrace();
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (held >= 0) { cancelHold(); sound(Sfx.DROP); return false; }   // 拿着零件：先放回去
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
                if (repeat > 0) return true;   // 单次操作，忽略按住连发
                if (state == PLAY) { if (winT < 0) action(); }
                else ok();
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
            if (state == PLAY) {
                if (winT >= 0) return true;
                if (repeat > 0 && repeat % 2 == 1) return true;   // 按住时慢一点连走
                int nx = curX + Logic.DX[d], ny = curY + Logic.DY[d];
                if (nx < 0 || ny < 0 || nx >= lg.w || ny >= lg.h) { if (repeat == 0) bump(Logic.DX[d], Logic.DY[d]); return true; }
                curX = nx; curY = ny;
                if (held >= 0) { pos[held] = ny * lg.w + nx; retrace(); }   // 拿着零件：一起走，光线跟着变
                sound(Sfx.MOVE);
                return true;
            }
            if (repeat > 0) return true;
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
            gemPulse = Math.max(0, gemPulse - dt * 3);
            float k = 1 - (float) Math.exp(-dt * 16);   // 光标、零件位置：指数缓出
            cx_ += (curX - cx_) * k; cy_ += (curY - cy_) * k;
            for (int i = 0; i < pos.length; i++) { px_[i] += (pos[i] % lg.w - px_[i]) * k; py_[i] += (pos[i] / lg.w - py_[i]) * k; }
            lift += ((held >= 0 ? 1 : 0) - lift) * (1 - (float) Math.exp(-dt * 12));
            if (state == PLAY && winT < 0) idleT += dt;
            // 水晶：光真正“长”到它那里才亮
            float sd = shownDist();
            int shownMask = 0;
            for (int g = 0; g < lg.gemPos.length; g++) {
                boolean on = ((litMask >> g) & 1) != 0 && sd >= segs.gemDist[g];
                if (on) shownMask |= 1 << g;
                if (on && !gemShown[g]) {
                    gemLitAt[g] = time;
                    gemPulse = 1;
                    if (state == PLAY) {
                        burst(cellX(lg.gemPos[g]), cellY(lg.gemPos[g]), 12, GEM[lg.gemCol[g]]);
                        sound(Sfx.GEM);
                    }
                } else if (!on && gemShown[g]) gemLitAt[g] = time;
                gemShown[g] = on;
            }
            if (state == PLAY && winT < 0 && held < 0 && shownMask == lg.all && litMask == lg.all) {
                winT = 0;
            }
            if (state == PLAY && winT >= 0) {
                winT += dt;
                if (winT > 0.45f && winT - dt <= 0.45f) {
                    for (int g = 0; g < lg.gemPos.length; g++) burst(cellX(lg.gemPos[g]), cellY(lg.gemPos[g]), 18, GEM[lg.gemCol[g]]);
                    pop(W / 2, 200, "全照亮啦！", Color.rgb(255, 241, 150), 66);
                }
                if (winT > 1.5f) win();
            }
            for (int i = 0; i < dustX.length; i++) { dustY[i] -= dt * 8; if (dustY[i] < -10) { dustY[i] = H + 10; dustX[i] = random.nextFloat() * W; } }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt;
                if (b.life <= 0) { freeBits.add(bits.remove(i)); continue; }
                b.x += b.vx * dt; b.y += b.vy * dt;
                b.vx *= 1 - dt * 2.5f; b.vy = b.vy * (1 - dt * 2.5f) + 40 * dt;
            }
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
        }

        private void burst(float x, float y, int cnt, int color) {
            for (int j = 0; j < cnt; j++) {
                Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
                double a = random.nextDouble() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 180;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f;
                b.size = 6 + random.nextFloat() * 8;
                b.color = random.nextInt(3) == 0 ? Color.WHITE : color;
                b.star = random.nextBoolean();
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.2f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float cs, gx, gy;
        private float cellX(int i) { return gx + (i % lg.w + 0.5f) * cs; }
        private float cellY(int i) { return gy + (i / lg.w + 0.5f) * cs; }

        private void layout() {
            cs = Math.min(Math.min(1420f / lg.w, 640f / lg.h), 140);
            gx = W / 2 - cs * lg.w / 2;
            gy = 505 - cs * lg.h / 2;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(20, 14, 40), Color.rgb(38, 26, 66), Color.rgb(56, 34, 80)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留透明度把背景压暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            float s = Math.min(w / W, h / H);
            c.save();
            c.translate((w - W * s) / 2, (h - H * s) / 2);
            c.scale(s, s);
            for (int i = 0; i < dustX.length; i++) {   // 飘着的小光点
                paint.setColor(Color.argb((int) (60 + 50 * Math.sin(time * 1.5f + dustP[i])), 255, 230, 180));
                c.drawCircle(dustX[i], dustY[i], 2.5f, paint);
            }
            layout();
            drawBoard(c);
            drawFx(c);
            drawHud(c);
            if (state != PLAY) drawCard(c);
            c.restore();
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
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(gx - 20, gy - 20, gx + cs * lg.w + 20, gy + cs * lg.h + 20);
            c.drawRoundRect(rect, 30, 30, paint);
            for (int i = 0; i < lg.w * lg.h; i++) {
                float l = gx + (i % lg.w) * cs, t = gy + (i / lg.w) * cs;
                char ch = lg.t[i];
                paint.setColor(((i % lg.w) + (i / lg.w)) % 2 == 0 ? Color.rgb(52, 40, 84) : Color.rgb(46, 35, 76));
                c.drawRect(l, t, l + cs + 0.5f, t + cs + 0.5f, paint);
                if (ch == '#') {
                    paint.setColor(Color.rgb(28, 22, 44));
                    rect.set(l + cs * 0.06f, t + cs * 0.1f, l + cs * 0.94f, t + cs * 0.98f);
                    c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                    paint.setColor(Color.rgb(96, 84, 128));
                    rect.set(l + cs * 0.06f, t + cs * 0.04f, l + cs * 0.94f, t + cs * 0.88f);
                    c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                    paint.setColor(Color.rgb(120, 108, 156));
                    c.drawRect(l + cs * 0.14f, t + cs * 0.12f, l + cs * 0.5f, t + cs * 0.4f, paint);
                    c.drawRect(l + cs * 0.55f, t + cs * 0.48f, l + cs * 0.86f, t + cs * 0.78f, paint);
                }
            }
            drawBeams(c);
            for (int i = 0; i < lg.w * lg.h; i++) {
                int ld = Logic.lampDir(lg.t[i]);
                if (ld >= 0) drawLamp(c, cellX(i), cellY(i), ld);
            }
            for (int g = 0; g < lg.gemPos.length; g++) drawGem(c, g);
            for (int p = 0; p < pos.length; p++) if (p != held) drawPiece(c, p);
            if (baby && state == PLAY && winT < 0) drawHint(c);
            if (held >= 0) drawPiece(c, held);
            drawCursor(c);
        }

        private void drawBeams(Canvas c) {
            float sd = shownDist();
            float fade = 1 - clamp01((time - fadeAt) / 0.25f);
            for (int pass = 0; pass < 3; pass++) {
                float wdt = pass == 0 ? cs * 0.34f : pass == 1 ? cs * 0.17f : cs * 0.06f;
                beam.setStrokeWidth(wdt * (pass == 0 ? 1 + 0.08f * (float) Math.sin(time * 5) : 1));
                if (fade > 0)
                    for (int i = 0; i < oldSegs.n; i++) if (oldGone[i]) drawSeg(c, oldSegs, i, 1, pass, fade);
                for (int i = 0; i < segs.n; i++) {
                    float f = clamp01(sd - segs.dist[i]);
                    if (f > 0) drawSeg(c, segs, i, f, pass, 1);
                }
            }
        }

        private void drawSeg(Canvas c, Logic.Segs s, int i, float f, int pass, float alpha) {
            int col = BEAM[s.col[i]];
            int a = pass == 0 ? 45 : pass == 1 ? 120 : 255;
            int cc = pass == 2 ? lerpColor(col, Color.WHITE, 0.65f) : col;
            beam.setColor(Color.argb((int) (a * alpha), Color.red(cc), Color.green(cc), Color.blue(cc)));
            float x0 = cellX(s.cell[i]), y0 = cellY(s.cell[i]);
            float L = s.len[i] * 0.5f * cs * f;
            c.drawLine(x0, y0, x0 + Logic.DX[s.d[i]] * L, y0 + Logic.DY[s.d[i]] * L, beam);
        }

        private static int lerpColor(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void drawLamp(Canvas c, float x, float y, int d) {
            c.save();
            c.translate(x, y);
            c.rotate(d * 90 - 90);   // 画的时候朝右
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawCircle(-cs * 0.12f, 0, cs * 0.3f, paint);
            paint.setColor(Color.rgb(255, 179, 0));
            path.reset();
            path.moveTo(-cs * 0.2f, -cs * 0.22f); path.lineTo(cs * 0.3f, -cs * 0.34f); path.lineTo(cs * 0.3f, cs * 0.34f); path.lineTo(-cs * 0.2f, cs * 0.22f); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            rect.set(cs * 0.22f, -cs * 0.34f, cs * 0.38f, cs * 0.34f);
            c.drawOval(rect, paint);
            paint.setShader(glow);
            c.save();
            c.translate(cs * 0.3f, 0);
            float gr = cs * (0.55f + 0.05f * (float) Math.sin(time * 4));
            c.scale(gr, gr);
            c.drawCircle(0, 0, 1, paint);
            c.restore();
            paint.setShader(null);
            paint.setColor(Color.rgb(255, 248, 225));   // 小眼睛
            c.drawCircle(-cs * 0.2f, -cs * 0.08f, cs * 0.06f, paint);
            c.drawCircle(-cs * 0.2f, cs * 0.08f, cs * 0.06f, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            c.drawCircle(-cs * 0.18f, -cs * 0.08f, cs * 0.03f, paint);
            c.drawCircle(-cs * 0.18f, cs * 0.08f, cs * 0.03f, paint);
            c.restore();
        }

        private void drawGem(Canvas c, int g) {
            float x = cellX(lg.gemPos[g]), y = cellY(lg.gemPos[g]);
            boolean on = gemShown[g];
            float p = clamp01((time - gemLitAt[g]) / 0.45f);
            float v = on ? easeOutCubic(p) : 1 - easeOutCubic(p);
            if (gemLitAt[g] < 0) v = on ? 1 : 0;
            float k = on && p < 1 ? 0.8f + 0.2f * easeOutBack(p) : 1;
            if (winT > 0.45f) k *= 1 + 0.08f * (float) Math.sin((winT - 0.45f) * 12);
            int col = GEM[lg.gemCol[g]];
            if (v > 0.02f) {
                paint.setShader(gemGlow[lg.gemCol[g]]);
                paint.setAlpha((int) (255 * v));
                c.save();
                c.translate(x, y);
                float gr = cs * (0.62f + 0.06f * (float) Math.sin(time * 3 + g));
                c.scale(gr, gr);
                c.drawCircle(0, 0, 1, paint);
                c.restore();
                paint.setShader(null);
                paint.setAlpha(255);
            }
            // 底座
            paint.setColor(Color.rgb(84, 70, 110));
            rect.set(x - cs * 0.28f, y + cs * 0.22f, x + cs * 0.28f, y + cs * 0.36f);
            c.drawRoundRect(rect, cs * 0.06f, cs * 0.06f, paint);
            int dark = lerpColor(col, Color.rgb(40, 30, 60), 0.6f);
            c.save();
            c.translate(x, y - cs * 0.04f);
            c.scale(cs * 0.3f * k, cs * 0.3f * k);
            paint.setColor(lerpColor(dark, col, v));
            c.drawPath(gem, paint);
            paint.setColor(Color.argb((int) (90 + 140 * v), 255, 255, 255));
            path.reset();
            path.moveTo(0, -1); path.lineTo(0.35f, -0.35f); path.lineTo(0, -0.1f); path.lineTo(-0.35f, -0.35f); path.close();
            c.drawPath(path, paint);
            c.restore();
            if (lg.gemCol[g] != 0) {   // 彩色水晶：底座上一个同色小圆点，提醒要同色的光
                paint.setColor(col);
                c.drawCircle(x, y + cs * 0.29f, cs * 0.05f, paint);
            }
            if (v > 0.5f) {   // 一闪一闪
                float tw = (float) Math.sin(time * 5 + g * 2);
                if (tw > 0.3f) drawStar(c, x + cs * 0.2f, y - cs * 0.25f, cs * 0.07f * tw, Color.WHITE);
            }
        }

        private void drawPiece(Canvas c, int p) {
            float x = gx + (px_[p] + 0.5f) * cs, y = gy + (py_[p] + 0.5f) * cs;
            float lf = p == held ? lift : 0;
            float k = 1 + 0.15f * lf;
            if (lf > 0.01f) {   // 拿起来：影子留在地上，零件浮起来
                paint.setColor(Color.argb((int) (90 * lf), 0, 0, 0));
                rect.set(x - cs * 0.32f, y + cs * 0.12f, x + cs * 0.32f, y + cs * 0.34f);
                c.drawOval(rect, paint);
                y -= cs * 0.18f * lf;
            }
            boolean mov = lg.pmov[p];
            // 底盘
            paint.setColor(mov ? Color.argb(110, 129, 199, 132) : Color.argb(90, 255, 255, 255));
            c.drawCircle(x, y, cs * 0.4f * k, paint);
            if (mov) {   // 能搬：四个小箭头
                paint.setColor(Color.argb(200, 200, 255, 200));
                for (int d = 0; d < 4; d++) {
                    c.save();
                    c.translate(x, y);
                    c.rotate(d * 90);
                    path.reset();
                    float r0 = cs * 0.42f * k;
                    path.moveTo(0, -r0 - cs * 0.06f); path.lineTo(cs * 0.06f, -r0 + cs * 0.02f); path.lineTo(-cs * 0.06f, -r0 + cs * 0.02f); path.close();
                    c.drawPath(path, paint);
                    c.restore();
                }
            } else if (lg.rotatable(p)) {   // 能转：一段带箭头的弧
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.035f);
                paint.setColor(Color.argb(170, 255, 236, 179));
                float r0 = cs * 0.45f * k;
                rect.set(x - r0, y - r0, x + r0, y + r0);
                c.drawArc(rect, -150, 70, false, paint);
                paint.setStyle(Paint.Style.FILL);
                float ax = x + r0 * (float) Math.cos(Math.toRadians(-80)), ay = y + r0 * (float) Math.sin(Math.toRadians(-80));
                path.reset();
                path.moveTo(ax + cs * 0.08f, ay); path.lineTo(ax - cs * 0.03f, ay - cs * 0.07f); path.lineTo(ax - cs * 0.03f, ay + cs * 0.07f); path.close();
                c.drawPath(path, paint);
            }
            int type = lg.ptype[p];
            c.save();
            c.translate(x, y);
            c.scale(k, k);
            if (type == Logic.FILTER) {
                int col = BEAM[lg.pcolor[p]];
                paint.setColor(Color.argb(150, Color.red(col), Color.green(col), Color.blue(col)));
                rect.set(-cs * 0.3f, -cs * 0.3f, cs * 0.3f, cs * 0.3f);
                c.drawRoundRect(rect, cs * 0.08f, cs * 0.08f, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.04f);
                paint.setColor(col);
                c.drawRoundRect(rect, cs * 0.08f, cs * 0.08f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(140, 255, 255, 255));
                c.drawRect(-cs * 0.22f, -cs * 0.22f, -cs * 0.12f, cs * 0.05f, paint);
            } else {
                c.rotate(curAngle(p));
                boolean split = type == Logic.SPLIT;
                if (split) {   // 分光棱镜：半透明的玻璃条 + 中间一颗小钻
                    paint.setColor(Color.argb(170, 128, 222, 234));
                    rect.set(-cs * 0.4f, -cs * 0.07f, cs * 0.4f, cs * 0.07f);
                    c.drawRoundRect(rect, cs * 0.05f, cs * 0.05f, paint);
                    paint.setColor(Color.argb(230, 224, 247, 250));
                    c.drawRect(-cs * 0.38f, -cs * 0.07f, cs * 0.38f, -cs * 0.03f, paint);
                    paint.setColor(Color.WHITE);
                    path.reset();
                    path.moveTo(0, -cs * 0.12f); path.lineTo(cs * 0.09f, 0); path.lineTo(0, cs * 0.12f); path.lineTo(-cs * 0.09f, 0); path.close();
                    c.drawPath(path, paint);
                } else {   // 镜子：深色背板 + 亮亮的镜面
                    paint.setColor(Color.rgb(69, 90, 100));
                    rect.set(-cs * 0.42f, -cs * 0.09f, cs * 0.42f, cs * 0.09f);
                    c.drawRoundRect(rect, cs * 0.05f, cs * 0.05f, paint);
                    paint.setColor(Color.rgb(207, 226, 236));
                    rect.set(-cs * 0.4f, -cs * 0.06f, cs * 0.4f, cs * 0.06f);
                    c.drawRoundRect(rect, cs * 0.04f, cs * 0.04f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawRect(-cs * 0.3f, -cs * 0.045f, -cs * 0.05f, -cs * 0.015f, paint);
                    paint.setColor(Color.rgb(255, 202, 40));
                    c.drawCircle(0, 0, cs * 0.05f, paint);
                }
            }
            c.restore();
        }

        private void drawCursor(Canvas c) {
            if (state != PLAY || winT >= 0) return;
            float bp = clamp01((time - bumpAt) / 0.3f);
            float shake = bp < 1 ? (float) Math.sin(bp * Math.PI * 4) * (1 - bp) * cs * 0.06f : 0;
            float x = gx + (cx_ + 0.5f) * cs + shake + bumpDx * shake, y = gy + (cy_ + 0.5f) * cs + bumpDy * shake;
            float br = 1 + 0.04f * (float) Math.sin(time * 6);
            float hs = cs * 0.48f * br;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cs * 0.06f);
            paint.setColor(held >= 0 ? Color.rgb(165, 214, 167) : Color.WHITE);
            rect.set(x - hs, y - hs, x + hs, y + hs);
            c.drawRoundRect(rect, cs * 0.18f, cs * 0.18f, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 宝宝模式：停 2.5 秒后，小手指着下一步该动的零件（转圈箭头 = 转它；虚影滑过去 = 把它搬到那里）。 */
        private void drawHint(Canvas c) {
            if (idleT < 2.5f) return;
            long key = 0;
            for (int i = 0; i < pos.length; i++) key = key * 131 + pos[i] * 2 + ori[i];
            key = key * 7 + (held + 1);
            if (key != hintFor) {
                hintFor = key;
                hintPiece = -1;
                int[] sp = pos.clone();
                if (held >= 0) sp[held] = heldFrom;
                int cost = lg.solve(sp, ori, 12);
                if (cost > 0) {
                    if (held >= 0 && lg.bestPos[held] != heldFrom) { hintPiece = held; hintTarget = lg.bestPos[held]; hintRotate = false; }
                    else if (held >= 0) { hintPiece = held; hintTarget = heldFrom; hintRotate = false; }
                    else {
                        int bd = 999;
                        for (int i = 0; i < pos.length; i++) {
                            boolean diff = lg.bestPos[i] != pos[i] || lg.bestOri[i] != ori[i];
                            if (!diff) continue;
                            int d = Math.abs(pos[i] % lg.w - curX) + Math.abs(pos[i] / lg.w - curY);
                            if (d < bd) { bd = d; hintPiece = i; hintRotate = lg.bestPos[i] == pos[i]; hintTarget = lg.bestPos[i]; }
                        }
                    }
                }
            }
            if (hintPiece < 0) return;
            float a = easeOutCubic(clamp01((idleT - 2.5f) / 0.5f));
            int from = held >= 0 ? pos[held] : pos[hintPiece];
            float x = cellX(from), y = cellY(from);
            if (hintRotate) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.06f);
                paint.setColor(Color.argb((int) (220 * a), 255, 213, 79));
                float r0 = cs * 0.56f;
                float sweep = 300 * easeInOutCubic((idleT * 0.8f) % 1f);
                rect.set(x - r0, y - r0, x + r0, y + r0);
                c.drawArc(rect, -90, Math.max(1, sweep), false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                float tx = cellX(hintTarget), ty = cellY(hintTarget);
                float ph = easeInOutCubic(((idleT - 2.5f) * 0.6f) % 1f);
                paint.setColor(Color.argb((int) (90 * a), 165, 214, 167));
                c.drawCircle(tx, ty, cs * 0.42f, paint);
                paint.setColor(Color.argb((int) (200 * a), 200, 255, 200));
                c.drawCircle(x + (tx - x) * ph, y + (ty - y) * ph, cs * 0.16f, paint);
                x = held >= 0 ? x + (tx - x) * ph : x;
                y = held >= 0 ? y + (ty - y) * ph : y;
            }
            float bob = (float) Math.abs(Math.sin(idleT * Math.PI * 1.6f));
            text.setTextSize(cs * 0.55f);
            text.setColor(Color.argb((int) (255 * a), 255, 255, 255));
            c.drawText("👆", x + cs * 0.15f, y + cs * 0.7f + bob * cs * 0.12f, text);
        }

        private void drawFx(Canvas c) {
            for (int i = 0; i < bits.size(); i++) {
                Bit b = bits.get(i);
                float a = b.life / b.max;
                int col = b.color;
                if (b.star) drawStar(c, b.x, b.y, b.size * (0.5f + 0.5f * a), Color.argb((int) (255 * a), Color.red(col), Color.green(col), Color.blue(col)));
                else { paint.setColor(Color.argb((int) (255 * a), Color.red(col), Color.green(col), Color.blue(col))); c.drawCircle(b.x, b.y, b.size * 0.4f * a + 1, paint); }
            }
            for (int i = 0; i < pops.size(); i++) {
                Pop p = pops.get(i);
                float t = p.age / p.life, k = easeOutBack(clamp01(p.age / 0.3f));
                float y = p.y - 60 * easeOutCubic(t);
                text.setTextSize(p.size * k);
                text.setColor(Color.argb((int) (255 * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f)), Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                c.drawText(p.s, p.x, y, text);
            }
        }

        private void pill(Canvas c, float left, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f, cx = left + pw / 2;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(left, cy - ph / 2, left + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度、靠左：数字变了也不左右晃
            c.drawText(str, left + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 38, cy = 60;
            float wa = pw("第 88 关", size);
            pill(c, 40, cy, "第 " + (level + 1) + " 关", size, Color.rgb(255, 236, 179), 1, wa);
            int lit = Integer.bitCount(litMask & gemShownMask());
            String g = "💎 " + lit + "/" + lg.gemPos.length;
            float wg = pw("💎 8/8", size);
            pill(c, W / 2 - wg / 2, cy, g, size, Color.rgb(178, 235, 242), 1 + 0.08f * (float) Math.sin(gemPulse * Math.PI), wg);
            String b = "步数 " + moves + "  最少 " + par;
            float wb = pw("步数 888  最少 88", size);
            pill(c, W - 40 - wb, cy, b, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(movePulse * Math.PI), wb);
            if (baby) pill(c, 40, cy + 72, "👶 宝宝模式", 30, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", 30));
            text.setTextSize(28);
            text.setColor(Color.argb(160, 255, 255, 255));
            c.drawText(held >= 0 ? "方向键 搬　OK 放下　返回 放回去" : "OK 转一转 / 拿起来", W / 2, 885, text);
        }

        private int gemShownMask() {
            int m = 0;
            for (int g = 0; g < gemShown.length; g++) if (gemShown[g]) m |= 1 << g;
            return m;
        }

        // ------------------------------------------------------------ 卡片

        private void drawCard(Canvas c) {
            float t = cardT, e = easeOutBack(t);
            paint.setColor(Color.argb((int) ((state == WIN ? 90 : 140) * easeOutCubic(t)), 0, 0, 10));
            c.drawRect(-2000, -2000, W + 2000, H + 2000, paint);
            float cw = 1080, ch = 660, cx = W / 2, cy = 470;
            c.save();
            c.translate(0, (1 - e) * 110);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 44, 30, 72));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setColor(Color.argb(110, 255, 241, 150));
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.FILL);
            float top = cy - ch / 2;
            String hint;
            if (state == TITLE) {
                // 标题上方一道光从左扫到右，碰到水晶
                float bw = 520 * easeOutCubic(clamp01(cardAge / 0.8f));
                beam.setStrokeWidth(26); beam.setColor(Color.argb(60, 255, 241, 150));
                c.drawLine(cx - 300, top + 70, cx - 300 + bw, top + 70, beam);
                beam.setStrokeWidth(8); beam.setColor(Color.argb(230, 255, 250, 210));
                c.drawLine(cx - 300, top + 70, cx - 300 + bw, top + 70, beam);
                float sv = cs; cs = 80;
                drawLamp(c, cx - 330, top + 70, 1);
                c.save(); c.translate(cx + 260, top + 72); c.scale(28, 28);
                paint.setColor(bw >= 519 ? GEM[3] : Color.rgb(50, 60, 90)); c.drawPath(gem, paint); c.restore();
                cs = sv;
                text.setColor(Color.rgb(255, 241, 150));
                text.setTextSize(76);
                c.drawText("反射光线", cx, top + 140, text);
                drawLevelGrid(c, cx, top + 170, cw - 120);
                hint = "◀ ▶ 选关　OK 开始";
            } else if (state == PAUSE) {
                text.setColor(Color.rgb(255, 241, 150));
                text.setTextSize(72);
                c.drawText("休息一下", cx, top + 110, text);
                drawMenu(c, cx, top + 290);
                hint = "OK 确定　再按返回 退出";
            } else {
                text.setColor(Color.rgb(255, 241, 150));
                text.setTextSize(78);
                c.drawText(level + 1 < nLevels ? "真棒！" : "全部通关啦！", cx, top + 110, text);
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (cardAge - 0.3f - i * 0.2f) / 0.35f;
                    float sk = easeOutBack(clamp01(sp));
                    if (sk <= 0) continue;
                    drawStar(c, cx + (i - 1) * 150, top + 250 - (i == 1 ? 20 : 0), 62 * sk, i < winStars ? Color.rgb(255, 222, 89) : Color.argb(90, 255, 255, 255));
                }
                text.setColor(Color.WHITE);
                text.setTextSize(40);
                c.drawText("步数 " + moves + "　最少 " + par + (newBest ? "　新纪录！" : ""), cx, top + 390, text);
                hint = level + 1 < nLevels ? "OK 下一关" : "OK 回到第一关";
            }
            drawToggles(c, cx, top + 510);
            text.setColor(Color.WHITE);
            text.setTextSize(40);
            c.drawText(hint, cx, top + 615, text);
            c.restore();
        }

        /** ▲ 音乐 ▼ 音效：两个小图标，关掉时画一道斜杠。 */
        private void drawToggles(Canvas c, float cx, float cy) {
            String[] ic = {"🎵", "🔊"};
            boolean[] on = {musicOn, soundOn};
            String[] key = {"▲", "▼"};
            for (int i = 0; i < 2; i++) {
                float x = cx + (i == 0 ? -110 : 110);
                paint.setColor(Color.argb(on[i] ? 70 : 30, 255, 255, 255));
                rect.set(x - 90, cy - 38, x + 90, cy + 38);
                c.drawRoundRect(rect, 38, 38, paint);
                text.setTextSize(30);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(key[i], x - 45, cy + 11, text);
                text.setTextSize(42);
                text.setColor(on[i] ? Color.WHITE : Color.argb(110, 255, 255, 255));
                c.drawText(ic[i], x + 30, cy + 15, text);
                if (!on[i]) {
                    paint.setStrokeWidth(6);
                    paint.setColor(Color.rgb(255, 120, 120));
                    c.drawLine(x + 5, cy + 26, x + 55, cy - 26, paint);
                }
            }
        }

        private void drawLevelGrid(Canvas c, float cx, float top, float width) {
            int cols = nLevels <= 12 ? 6 : nLevels <= 24 ? 8 : 10;
            int rows = (nLevels + cols - 1) / cols;
            float tw = Math.min(width / cols, 112), th = Math.min(tw * 0.95f, 270f / rows);
            float left = cx - tw * cols / 2;
            float sx = left + (level % cols) * tw, sy = top + (level / cols) * th;
            if (selX < 0) { selX = sx; selY = sy; }
            selX += (sx - selX) * 0.25f; selY += (sy - selY) * 0.25f;   // 选框缓动滑过去
            paint.setColor(Color.WHITE);
            rect.set(selX + 2, selY + 2, selX + tw - 2, selY + th - 2);
            c.drawRoundRect(rect, 22, 22, paint);
            for (int i = 0; i < nLevels; i++) {
                float x = left + (i % cols) * tw, y = top + (i / cols) * th;
                boolean open = i <= unlocked, sel = i == level;
                if (!sel) {
                    paint.setColor(open ? Color.argb(60, 255, 255, 255) : Color.argb(22, 255, 255, 255));
                    rect.set(x + 7, y + 7, x + tw - 7, y + th - 7);
                    c.drawRoundRect(rect, 18, 18, paint);
                }
                if (open) {
                    text.setColor(sel ? Color.rgb(44, 30, 72) : Color.WHITE);
                    text.setTextSize(th * 0.38f);
                    c.drawText(String.valueOf(i + 1), x + tw / 2, y + th * 0.52f, text);
                    int st = prefs.getInt("stars" + i + sfx_, 0);
                    for (int j = 0; j < 3; j++)
                        drawStar(c, x + tw / 2 + (j - 1) * th * 0.2f, y + th * 0.76f, th * 0.085f,
                                j < st ? Color.rgb(255, 200, 40) : (sel ? Color.argb(70, 44, 30, 72) : Color.argb(70, 255, 255, 255)));
                } else {
                    text.setTextSize(th * 0.34f);
                    text.setColor(Color.WHITE);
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
                paint.setColor(Color.argb(50, 255, 255, 255));
                rect.set(x - iw / 2, cy - 90, x + iw / 2, cy + 90);
                c.drawRoundRect(rect, 40, 40, paint);
            }
            paint.setColor(Color.rgb(255, 222, 89));
            rect.set(selX - iw / 2, cy - 90, selX + iw / 2, cy + 90);
            c.drawRoundRect(rect, 40, 40, paint);
            String[] lab = {"继续", "重玩", "选关"};
            for (int i = 0; i < 3; i++) {
                float x = cx + (i - 1) * gap;
                int col = i == menuSel ? Color.rgb(44, 30, 72) : Color.WHITE;
                drawIcon(c, i, x, cy - 22, 40, col);
                text.setColor(col);
                text.setTextSize(36);
                c.drawText(lab[i], x, cy + 66, text);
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
