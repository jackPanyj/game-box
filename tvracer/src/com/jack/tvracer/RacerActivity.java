package com.jack.tvracer;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

/**
 * 小车大赛：俯视角卡丁车，4 条代码画出来的环形赛道，3 圈定胜负，和 5 辆电脑小车比赛。
 * ◀ ▶ 转弯（方向盘有缓动），OK / ▲ 踩油门（按一下就一直踩着，因为遥控器一次只能按一个键），▼ 刹车（按住）。
 * 高速转弯按住方向一会儿（或者转弯时按 ▼）就会漂移：地上留下轮胎印，漂得久松开后小加速。
 * 地上的黄色箭头是加速带；问号盒子随机给道具，拿到马上生效：泡泡护盾、闪亮星星（加速 + 撞开别人）、黏黏蜂蜜（丢在身后）。
 * 双人：遥控器 = 1P，手柄 = 2P，可以选分屏或同屏。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：自动踩油门、方向辅助把车往赛道中间带、电脑车慢很多、不会被电脑丢蜂蜜，成绩单独记。
 */
public class RacerActivity extends Activity {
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

    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入）----
    private int padDir = -1;
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir], true);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int SOLO = 0, SPLIT = 1, SHARED = 2;
        private static final int N = 720, LAPS = 3, AIS = 5;
        private static final float HW = 150, WORLD_W = 3200, WORLD_H = 2200, TS = 0.6f, CAR_R = 26;
        private static final int NONE = 0, BUBBLE = 1, STAR = 2, HONEY = 3;
        private static final String[] MODE_NAMES = {"单人比赛", "双人 · 分屏", "双人 · 同屏"};
        private static final String[] TRACK_NAMES = {"草地大圆环", "海边弯弯道", "雪山之字路", "糖果城堡"};
        private static final float[][] TRACK_PTS = {
                {600, 500, 1600, 380, 2600, 500, 2900, 1100, 2600, 1700, 1600, 1820, 600, 1700, 300, 1100},
                {500, 600, 1300, 350, 2200, 450, 2850, 900, 2700, 1600, 2000, 1850, 1600, 1380, 1100, 1800, 500, 1650, 300, 1100},
                {400, 500, 1000, 350, 1500, 800, 2000, 350, 2700, 500, 2900, 1200, 2400, 1800, 1600, 1650, 800, 1850, 300, 1300},
                {500, 450, 1200, 400, 1650, 780, 2150, 430, 2750, 520, 2950, 1050, 2750, 1600, 2250, 1880, 1700, 1480, 1150, 1880, 600, 1800, 300, 1300, 320, 800},
        };
        private static final int[] GROUND = {Color.rgb(124, 179, 66), Color.rgb(238, 214, 158), Color.rgb(232, 236, 240), Color.rgb(248, 187, 208)};
        private static final int[] ROAD = {Color.rgb(97, 97, 97), Color.rgb(121, 110, 99), Color.rgb(84, 110, 122), Color.rgb(121, 85, 72)};
        private static final int[] AI_COLORS = {Color.rgb(239, 83, 80), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.rgb(255, 152, 0), Color.rgb(240, 98, 146)};
        private static final String[] AI_NAMES = {"小红", "小绿", "小紫", "小橙", "小粉"};
        private static final int P1_COLOR = Color.rgb(255, 202, 40), P2_COLOR = Color.rgb(79, 195, 247);

        static final class Track {
            final float[] x = new float[N], y = new float[N], nx = new float[N], ny = new float[N], head = new float[N], turn = new float[N];
            float len;
            final Path path = new Path();
            int[] pads, boxes;
        }

        static final class Car {
            float x, y, a, vx, vy, steer, prog, boostT, driftT, spinT, spinMax = 1, slowT, shieldT, starT, itemRoll, itemShow;
            float padCD, wrongT, sq, finishT, laneOff, phase, maxV, steerHeldT, bumpCD, dustT, rubber = 1;
            int idx, item, lastItem, human = -1, place, rank, lapShown, color, driftDir;
            boolean drifting, finished, offTrack, hasPrev;
            final float[] pwx = new float[2], pwy = new float[2];
            String name;
        }

        static final class Ctl { boolean left, right, brake, throttle; }
        static final class Box { float x, y, respawn; }
        static final class Pad { float x, y, a; }
        static final class Honey { float x, y, age; Car owner; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Cam { float x, y, a, zoom = 1; }

        private final Track[] tracks = new Track[4];
        private Track T;
        private Bitmap bmp;
        private int bmpTrack = -1;
        private final ArrayList<Car> cars = new ArrayList<>();
        private final Car[] humans = new Car[2];
        private final Car[] order = new Car[8];
        private final Ctl[] ctl = {new Ctl(), new Ctl()};
        private final ArrayList<Box> boxes = new ArrayList<>();
        private final ArrayList<Pad> pads = new ArrayList<>();
        private final ArrayList<Honey> honeys = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private static final int MAXSK = 700;
        private final float[] sk = new float[MAXSK * 4], skAge = new float[MAXSK];
        private int skHead, skCount;
        private final Cam[] cams = {new Cam(), new Cam()};
        private final Cam shared = new Cam();

        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";

        private int state = TITLE, menuStep, mode, track, humanCount = 1, finishedCount;
        private float time, cardT, menuPulse, countT, countPulse, raceT, endT, podT, shake, farT;
        private int lastCount;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("racer", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(2, prefs.getInt("mode", 0)));
            track = Math.max(0, Math.min(3, prefs.getInt("track", 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 4; i++) tracks[i] = buildTrack(i);
            T = tracks[track];
            setFocusable(true);
        }

        // ------------------------------------------------------------ 赛道

        private static float wrap(float a) {
            while (a > Math.PI) a -= (float) (2 * Math.PI);
            while (a < -Math.PI) a += (float) (2 * Math.PI);
            return a;
        }

        /** 闭合的 Catmull-Rom 曲线穿过控制点，再按弧长等距取 N 个点。 */
        private static Track buildTrack(int id) {
            float[] p = TRACK_PTS[id];
            int m = p.length / 2, per = 60, dn = m * per;
            float[] dx = new float[dn + 1], dy = new float[dn + 1], cum = new float[dn + 1];
            for (int j = 0; j < m; j++) {
                int i0 = (j - 1 + m) % m, i1 = j, i2 = (j + 1) % m, i3 = (j + 2) % m;
                for (int k = 0; k < per; k++) {
                    float t = k / (float) per, t2 = t * t, t3 = t2 * t;
                    dx[j * per + k] = cr(p[i0 * 2], p[i1 * 2], p[i2 * 2], p[i3 * 2], t, t2, t3);
                    dy[j * per + k] = cr(p[i0 * 2 + 1], p[i1 * 2 + 1], p[i2 * 2 + 1], p[i3 * 2 + 1], t, t2, t3);
                }
            }
            dx[dn] = dx[0]; dy[dn] = dy[0];
            for (int i = 1; i <= dn; i++) cum[i] = cum[i - 1] + (float) Math.hypot(dx[i] - dx[i - 1], dy[i] - dy[i - 1]);
            Track tr = new Track();
            tr.len = cum[dn];
            int j = 0;
            for (int i = 0; i < N; i++) {
                float sv = i * tr.len / N;
                while (cum[j + 1] < sv) j++;
                float f = (sv - cum[j]) / Math.max(0.001f, cum[j + 1] - cum[j]);
                tr.x[i] = dx[j] + (dx[j + 1] - dx[j]) * f;
                tr.y[i] = dy[j] + (dy[j + 1] - dy[j]) * f;
            }
            for (int i = 0; i < N; i++) {
                int a = (i - 1 + N) % N, b = (i + 1) % N;
                float h = (float) Math.atan2(tr.y[b] - tr.y[a], tr.x[b] - tr.x[a]);
                tr.head[i] = h;
                tr.nx[i] = (float) -Math.sin(h);
                tr.ny[i] = (float) Math.cos(h);
            }
            for (int i = 0; i < N; i++) {   // 前方 30 个点内最大的转角，电脑用来提前减速
                float mx = 0;
                for (int k = 4; k <= 30; k += 2) mx = Math.max(mx, Math.abs(wrap(tr.head[(i + k) % N] - tr.head[i])));
                tr.turn[i] = mx;
            }
            tr.path.moveTo(tr.x[0], tr.y[0]);
            for (int i = 1; i < N; i++) tr.path.lineTo(tr.x[i], tr.y[i]);
            tr.path.close();
            tr.pads = new int[]{(int) (N * (0.1f + id * 0.02f)), (int) (N * 0.47f), (int) (N * 0.79f)};
            tr.boxes = new int[]{(int) (N * 0.3f), (int) (N * 0.64f)};
            return tr;
        }

        private static float cr(float p0, float p1, float p2, float p3, float t, float t2, float t3) {
            return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
        }

        private float distToTrack(Track tr, float x, float y) {
            float bd = Float.MAX_VALUE;
            for (int i = 0; i < N; i += 2) {
                float dx = x - tr.x[i], dy = y - tr.y[i], d = dx * dx + dy * dy;
                if (d < bd) bd = d;
            }
            return (float) Math.sqrt(bd);
        }

        private float wallOff() { return baby ? HW + 55 : HW + 120; }

        /** 把赛道（地面、装饰、路肩、路面、起跑线、轮胎墙）提前画进一张位图，比赛时每帧只贴图。 */
        private void ensureBitmap() {
            if (bmpTrack == track && bmp != null) return;
            if (bmp != null) { bmp.recycle(); bmp = null; }
            Track tr = tracks[track];
            try {
                bmp = Bitmap.createBitmap((int) (WORLD_W * TS), (int) (WORLD_H * TS), Bitmap.Config.RGB_565);
            } catch (OutOfMemoryError e) {
                bmp = null; bmpTrack = -1; return;
            }
            bmpTrack = track;
            Canvas bc = new Canvas(bmp);
            bc.scale(TS, TS);
            bc.drawColor(GROUND[track]);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Random r = new Random(track * 7919L + 13);
            // 地面小斑点
            for (int i = 0; i < 260; i++) {
                p.setColor(darker(GROUND[track], 0.93f + r.nextFloat() * 0.04f));
                bc.drawCircle(r.nextFloat() * WORLD_W, r.nextFloat() * WORLD_H, 20 + r.nextFloat() * 50, p);
            }
            // 装饰：离赛道远一点
            for (int i = 0; i < 170; i++) {
                float x = r.nextFloat() * WORLD_W, y = r.nextFloat() * WORLD_H;
                if (distToTrack(tr, x, y) < wallOff() + 70) continue;
                decor(bc, p, r, x, y);
            }
            // 路肩：红白相间
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(HW * 2 + 36);
            Path seg = new Path();
            for (int i = 0; i < N; i += 8) {   // 每 8 个点一段，红白交替
                seg.reset();
                seg.moveTo(tr.x[i], tr.y[i]);
                for (int k = 1; k <= 8; k++) { int b = (i + k) % N; seg.lineTo(tr.x[b], tr.y[b]); }
                p.setColor((i / 8) % 2 == 0 ? Color.rgb(229, 57, 53) : Color.WHITE);
                bc.drawPath(seg, p);
            }
            p.setStrokeWidth(HW * 2);
            p.setColor(ROAD[track]);
            bc.drawPath(tr.path, p);
            p.setStrokeWidth(HW * 2 - 30);
            p.setColor(darker(ROAD[track], 1.08f));
            bc.drawPath(tr.path, p);
            // 中间虚线
            p.setStrokeWidth(8);
            p.setColor(Color.argb(150, 255, 255, 255));
            for (int i = 0; i < N; i += 14) {
                int b = (i + 6) % N;
                bc.drawLine(tr.x[i], tr.y[i], tr.x[b], tr.y[b], p);
            }
            p.setStyle(Paint.Style.FILL);
            // 起跑线：黑白格子
            bc.save();
            bc.translate(tr.x[0], tr.y[0]);
            bc.rotate((float) Math.toDegrees(tr.head[0]));
            for (int k = 0; k < 10; k++)
                for (int row = 0; row < 2; row++) {
                    p.setColor((k + row) % 2 == 0 ? Color.WHITE : Color.rgb(33, 33, 33));
                    bc.drawRect(-15 + row * 15, -HW + k * 30, row * 15, -HW + (k + 1) * 30, p);
                }
            bc.restore();
            // 轮胎墙：一圈彩色小轮胎，撞上会被弹回赛道
            float wo = wallOff() + 18;
            for (int i = 0; i < N; i += 5) {
                for (int sd = -1; sd <= 1; sd += 2) {
                    float x = tr.x[i] + tr.nx[i] * wo * sd, y = tr.y[i] + tr.ny[i] * wo * sd;
                    if (distToTrack(tr, x, y) < wo - 25) continue;
                    p.setColor(Color.rgb(55, 71, 79));
                    bc.drawCircle(x, y, 17, p);
                    p.setColor((i / 5) % 3 == 0 ? Color.rgb(255, 213, 79) : (i / 5) % 3 == 1 ? Color.rgb(239, 83, 80) : Color.rgb(100, 181, 246));
                    bc.drawCircle(x, y, 9, p);
                }
            }
        }

        private static int darker(int c, float f) {
            return Color.rgb(Math.min(255, (int) (Color.red(c) * f)), Math.min(255, (int) (Color.green(c) * f)), Math.min(255, (int) (Color.blue(c) * f)));
        }

        private void decor(Canvas bc, Paint p, Random r, float x, float y) {
            int k = r.nextInt(3);
            switch (track) {
                case 0:   // 草地：圆树、小花
                    if (k < 2) {
                        p.setColor(Color.argb(50, 0, 0, 0)); bc.drawCircle(x + 14, y + 14, 60, p);
                        p.setColor(Color.rgb(56, 142, 60)); bc.drawCircle(x, y, 60, p);
                        p.setColor(Color.rgb(76, 175, 80)); bc.drawCircle(x - 16, y - 16, 36, p);
                    } else flowers(bc, p, r, x, y);
                    break;
                case 1:   // 海边：小水塘、椰子树、贝壳
                    if (k == 0) {
                        p.setColor(Color.rgb(79, 195, 247)); rect.set(x - 120, y - 70, x + 120, y + 70); bc.drawOval(rect, p);
                        p.setColor(Color.argb(120, 255, 255, 255)); rect.set(x - 60, y - 30, x + 10, y - 14); bc.drawOval(rect, p);
                    } else if (k == 1) {
                        p.setColor(Color.argb(50, 0, 0, 0)); bc.drawCircle(x + 12, y + 12, 50, p);
                        p.setColor(Color.rgb(46, 125, 50));
                        for (int i = 0; i < 5; i++) {
                            bc.save(); bc.rotate(i * 72 + r.nextInt(20), x, y);
                            rect.set(x, y - 14, x + 70, y + 14); bc.drawOval(rect, p);
                            bc.restore();
                        }
                        p.setColor(Color.rgb(141, 110, 99)); bc.drawCircle(x, y, 14, p);
                    } else {
                        p.setColor(Color.rgb(255, 204, 188)); bc.drawCircle(x, y, 18, p);
                        p.setColor(Color.rgb(255, 171, 145)); bc.drawCircle(x, y, 9, p);
                    }
                    break;
                case 2:   // 雪山：带雪的松树、小雪人
                    if (k < 2) {
                        p.setColor(Color.argb(40, 0, 0, 0)); bc.drawCircle(x + 12, y + 12, 55, p);
                        p.setColor(Color.rgb(46, 125, 50)); bc.drawCircle(x, y, 55, p);
                        p.setColor(Color.rgb(27, 94, 32)); bc.drawCircle(x, y, 32, p);
                        p.setColor(Color.WHITE); bc.drawCircle(x - 10, y - 12, 18, p);
                    } else {
                        p.setColor(Color.argb(40, 0, 0, 0)); bc.drawCircle(x + 10, y + 10, 40, p);
                        p.setColor(Color.WHITE); bc.drawCircle(x, y, 40, p); bc.drawCircle(x, y - 46, 26, p);
                        p.setColor(Color.rgb(255, 112, 67)); bc.drawCircle(x, y - 42, 6, p);
                        p.setColor(Color.rgb(33, 33, 33)); bc.drawCircle(x - 9, y - 52, 4, p); bc.drawCircle(x + 9, y - 52, 4, p);
                    }
                    break;
                default:   // 糖果：棒棒糖、纸杯蛋糕、糖豆
                    if (k == 0) {
                        int[] cs = {Color.rgb(239, 83, 80), Color.rgb(255, 238, 88), Color.rgb(129, 212, 250), Color.rgb(174, 213, 129)};
                        p.setColor(Color.argb(40, 0, 0, 0)); bc.drawCircle(x + 10, y + 10, 50, p);
                        for (int i = 4; i >= 1; i--) { p.setColor(cs[i % 4]); bc.drawCircle(x, y, i * 12.5f, p); }
                    } else if (k == 1) {
                        p.setColor(Color.rgb(141, 110, 99)); rect.set(x - 40, y - 20, x + 40, y + 40); bc.drawRoundRect(rect, 12, 12, p);
                        p.setColor(Color.rgb(255, 245, 250)); bc.drawCircle(x, y - 26, 40, p);
                        p.setColor(Color.rgb(229, 57, 53)); bc.drawCircle(x, y - 54, 12, p);
                    } else {
                        int[] cs = {Color.rgb(255, 167, 38), Color.rgb(171, 71, 188), Color.rgb(102, 187, 106), Color.WHITE};
                        for (int i = 0; i < 5; i++) {
                            p.setColor(cs[r.nextInt(4)]);
                            bc.drawCircle(x + r.nextFloat() * 70 - 35, y + r.nextFloat() * 70 - 35, 10, p);
                        }
                    }
            }
        }

        private void flowers(Canvas bc, Paint p, Random r, float x, float y) {
            int[] cs = {Color.rgb(255, 245, 157), Color.WHITE, Color.rgb(248, 187, 208)};
            for (int f = 0; f < 4; f++) {
                float fx = x + r.nextFloat() * 90 - 45, fy = y + r.nextFloat() * 90 - 45;
                p.setColor(cs[r.nextInt(3)]);
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.PI * 2 / 5;
                    bc.drawCircle(fx + (float) Math.cos(a) * 9, fy + (float) Math.sin(a) * 9, 7, p);
                }
                p.setColor(Color.rgb(255, 193, 7));
                bc.drawCircle(fx, fy, 5, p);
            }
        }

        // ------------------------------------------------------------ 流程

        private void startRace() {
            T = tracks[track];
            ensureBitmap();
            cars.clear(); boxes.clear(); pads.clear(); honeys.clear(); bits.clear(); pops.clear();
            skHead = 0; skCount = 0;
            humanCount = mode == SOLO ? 1 : 2;
            humans[0] = humans[1] = null;
            int total = humanCount + AIS;
            int ai = 0;
            float[] skills = new float[AIS];
            for (int i = 0; i < AIS; i++) skills[i] = baby ? 0.55f + i * 0.03f : 0.86f + i * 0.025f;
            for (int slot = 0; slot < total; slot++) {
                Car c = new Car();
                boolean human = humanCount == 1 ? slot == 3 : (slot == 3 || slot == 4);
                if (human) {
                    int h = humans[0] == null ? 0 : 1;
                    c.human = h; humans[h] = c;
                    c.color = h == 0 ? P1_COLOR : P2_COLOR;
                    c.name = humanCount == 1 ? "你" : (h == 0 ? "1P" : "2P");
                    c.maxV = 560;
                } else {
                    c.color = AI_COLORS[ai];
                    c.name = AI_NAMES[ai];
                    c.maxV = 560 * skills[AIS - 1 - ai];
                    c.laneOff = (random.nextFloat() - 0.5f) * 110;
                    c.phase = random.nextFloat() * 6.28f;
                    ai++;
                }
                int row = slot / 2, col = slot % 2;
                int pr = -6 - row * 9 - col * 3;
                int idx = ((pr % N) + N) % N;
                float lat = col == 0 ? -62 : 62;
                c.x = T.x[idx] + T.nx[idx] * lat; c.y = T.y[idx] + T.ny[idx] * lat;
                c.a = T.head[idx]; c.idx = idx; c.prog = pr;
                cars.add(c);
            }
            for (int bi : T.boxes)
                for (int k = -1; k <= 1; k++) {
                    Box b = new Box();
                    b.x = T.x[bi] + T.nx[bi] * k * 90; b.y = T.y[bi] + T.ny[bi] * k * 90;
                    boxes.add(b);
                }
            for (int i = 0; i < T.pads.length; i++) {
                int pi = T.pads[i];
                float off = i == 0 ? 0 : (i == 1 ? -55 : 55);
                Pad p = new Pad();
                p.x = T.x[pi] + T.nx[pi] * off; p.y = T.y[pi] + T.ny[pi] * off; p.a = T.head[pi];
                pads.add(p);
            }
            for (int i = 0; i < 2; i++) { Ctl k = ctl[i]; k.left = k.right = k.brake = false; k.throttle = false; }
            for (int i = 0; i < humanCount; i++) {
                Car c = humans[i];
                Cam cm = cams[i];
                cm.x = c.x + (float) Math.cos(c.a) * 120; cm.y = c.y + (float) Math.sin(c.a) * 120; cm.a = c.a;
            }
            shared.x = (humans[0].x + (humanCount > 1 ? humans[1].x : humans[0].x)) / 2;
            shared.y = (humans[0].y + (humanCount > 1 ? humans[1].y : humans[0].y)) / 2;
            shared.zoom = 0.7f;
            finishedCount = 0; raceT = 0; endT = 0; farT = 0; newRecord = false;
            countT = 3.6f; lastCount = 4;
            state = PLAY;
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void raceOver() {
            // 没跑完的车按当前进度排名次
            ArrayList<Car> rest = new ArrayList<>();
            for (Car c : cars) if (!c.finished) rest.add(c);
            while (!rest.isEmpty()) {
                Car best = rest.get(0);
                for (Car c : rest) if (c.prog > best.prog) best = c;
                best.place = ++finishedCount;
                rest.remove(best);
            }
            String pk = "place_" + track + sfx_, tk = "time_" + track + sfx_;
            int bp = prefs.getInt(pk, 99), bt = prefs.getInt(tk, 0);
            SharedPreferences.Editor ed = prefs.edit();
            for (int i = 0; i < humanCount; i++) {
                Car h = humans[i];
                if (h.place < bp) { bp = h.place; ed.putInt(pk, bp); newRecord = true; }
                int ms = (int) (h.finishT * 1000);
                if (h.finished && (bt == 0 || ms < bt)) { bt = ms; ed.putInt(tk, bt); newRecord = true; }
            }
            ed.apply();
            state = OVER; cardT = -0.1f; podT = 0;
            if (music != null) music.pause();
            int bestPlace = humans[0].place;
            if (humanCount > 1) bestPlace = Math.min(bestPlace, humans[1].place);
            sound(bestPlace <= 3 ? Sfx.PODIUM : Sfx.CHEER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; menuStep = 1; cardT = 0; return false; }
            if (state == TITLE && menuStep == 1) { menuStep = 0; cardT = 0.5f; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y
                    || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_R2;
        }

        private int who(boolean pad) { return humanCount > 1 && pad ? 1 : 0; }

        boolean keyDown(int k, int repeat, boolean pad) {
            boolean ok = isOk(k);
            boolean dir = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            boolean brakeKey = k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_L2;
            if (!ok && !dir && !brakeKey) return false;
            if (state == PLAY) {
                Ctl c = ctl[who(pad)];
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) c.left = true;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) c.right = true;
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN || brakeKey) c.brake = true;
                else { if (!c.throttle && countT <= 0 && repeat == 0) sound(Sfx.REV); c.throttle = true; }
                return true;
            }
            if (repeat > 0 || brakeKey) return true;
            if (ok) {
                if (state == TITLE) {
                    if (menuStep == 0) { menuStep = 1; cardT = 0.5f; sound(Sfx.CLICK); }
                    else startRace();
                } else if (state == OVER && cardT > 0.6f) startRace();
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    for (Ctl c : ctl) { c.left = c.right = c.brake = false; }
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
                    if (state == TITLE && menuStep == 0) {
                        mode = (mode + d + 3) % 3; prefs.edit().putInt("mode", mode).apply();
                        menuPulse = 1; sound(Sfx.CLICK);
                    } else if (state == TITLE) {
                        track = (track + d + 4) % 4; prefs.edit().putInt("track", track).apply();
                        T = tracks[track];
                        menuPulse = 1; sound(Sfx.CLICK);
                    } else if (state == PAUSE && d < 0) startRace();
                    return true;
                }
            }
            return true;
        }

        boolean keyUp(int k, boolean pad) {
            Ctl c = ctl[who(pad)];
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { c.left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { c.right = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_L2) { c.brake = false; return true; }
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
            if (bmp != null) { bmp.recycle(); bmp = null; bmpTrack = -1; }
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
            menuPulse = Math.max(0, menuPulse - dt * 4);
            countPulse = Math.max(0, countPulse - dt * 1.6f);
            shake = Math.max(0, shake - dt);
            if (state == OVER) podT += dt;
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 1 - dt * 2.5f; b.vy *= 1 - dt * 2.5f;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            if (state != PLAY) return;

            if (countT > 0) {   // 倒计时：3、2、1、出发！
                countT -= dt;
                int n = (int) Math.ceil(countT);
                if (n < lastCount && n <= 3) {
                    lastCount = n; countPulse = 1;
                    sound(n > 0 ? Sfx.COUNT : Sfx.GO);
                }
                updateCams(dt);
                return;
            }
            raceT += dt;
            for (int i = 0; i < skCount; i++) skAge[i] += dt;
            for (Car c : cars) control(c, dt);
            collideCars();
            for (Car c : cars) interact(c, dt);
            for (int i = honeys.size() - 1; i >= 0; i--) { Honey h = honeys.get(i); h.age += dt; if (h.age > 22) honeys.remove(i); }
            for (Box b : boxes) b.respawn = Math.max(0, b.respawn - dt);
            rank();
            sharedCatchUp(dt);
            updateCams(dt);
            if (endT > 0) { endT -= dt; if (endT <= 0) raceOver(); }
        }

        private float fwdSpeed(Car c) { return c.vx * (float) Math.cos(c.a) + c.vy * (float) Math.sin(c.a); }

        private float aiSteer(Car c, float off) {
            float fwd = Math.max(0, fwdSpeed(c));
            int look = 9 + (int) (fwd / 45);
            int ti = (c.idx + look) % N;
            float tx = T.x[ti] + T.nx[ti] * off, ty = T.y[ti] + T.ny[ti] * off;
            float want = (float) Math.atan2(ty - c.y, tx - c.x);
            return Math.max(-1, Math.min(1, wrap(want - c.a) * 2.6f));
        }

        private void control(Car c, float dt) {
            float fwd = fwdSpeed(c);
            if (c.human >= 0 && !c.finished) {
                Ctl k = ctl[c.human];
                float in = (k.right ? 1 : 0) - (k.left ? 1 : 0);
                boolean thr = baby || k.throttle, brk = k.brake;
                c.steerHeldT = in != 0 ? c.steerHeldT + dt : 0;
                float st = in;
                if (baby) {   // 方向辅助：不按的时候自己沿着赛道开，按了也会帮一把
                    float as = aiSteer(c, 0);
                    st = in == 0 ? as * 0.9f : Math.max(-1, Math.min(1, in * 0.75f + as * 0.35f));
                }
                // 漂移：高速转弯按住方向一会儿，或者转弯时踩 ▼
                if (!c.drifting && in != 0 && fwd > c.maxV * 0.58f && (c.steerHeldT > 0.4f || brk)) {
                    c.drifting = true; c.driftDir = (int) in; c.driftT = 0;
                    sound(Sfx.SKID);
                }
                if (c.drifting && (in != c.driftDir || fwd < c.maxV * 0.33f)) endDrift(c);
                if (c.drifting) { brk = false; c.driftT += dt; }
                if (fwd > 60 && Math.abs(wrap(T.head[c.idx] - c.a)) > 2.2f) c.wrongT += dt; else c.wrongT = Math.max(0, c.wrongT - dt * 2);
                drive(c, st, thr, brk, dt);
            } else {
                float off = c.human >= 0 ? 0 : c.laneOff + (float) Math.sin(time * 0.35f + c.phase) * 35;
                float st = aiSteer(c, off);
                float tgt = c.maxV * c.rubber * (1 - Math.max(0, Math.min(0.42f, (T.turn[c.idx] - 0.45f) * 0.38f)));
                if (c.human >= 0) tgt = c.maxV * 0.7f;
                boolean thr = fwd < tgt, brk = fwd > tgt + 90;
                drive(c, st, thr, brk, dt);
            }
        }

        private void endDrift(Car c) {
            c.drifting = false;
            if (c.driftT > 0.9f) {   // 漂得够久：松开小加速
                c.boostT = Math.max(c.boostT, c.driftT > 1.8f ? 1.0f : 0.6f);
                sound(Sfx.TURBO);
                pop(c, "加速！", Color.rgb(255, 171, 64));
            }
            c.driftT = 0;
        }

        private void drive(Car c, float steerIn, boolean thr, boolean brk, float dt) {
            float fx = (float) Math.cos(c.a), fy = (float) Math.sin(c.a);
            float fwd = c.vx * fx + c.vy * fy, lat = -c.vx * fy + c.vy * fx;
            float maxV = c.maxV;
            if (c.offTrack && c.boostT <= 0 && c.starT <= 0) maxV *= 0.5f;
            if (c.slowT > 0) maxV *= 0.45f;
            boolean boost = c.boostT > 0;
            if (boost) maxV = c.maxV * 1.45f;
            c.steer += (steerIn - c.steer) * Math.min(1, dt * 8);   // 方向盘缓动
            if (boost) fwd = Math.min(maxV, fwd + 950 * dt);
            else if (thr && fwd < maxV) fwd = Math.min(maxV, fwd + 400 * dt * (1 - 0.45f * Math.max(0, fwd) / maxV));
            if (brk) { if (fwd > 20) fwd -= 950 * dt; else fwd = Math.max(-170, fwd - 320 * dt); }
            if (!thr && !brk && !boost) fwd *= (float) Math.exp(-0.9f * dt);
            if (fwd > maxV) fwd -= (fwd - maxV) * Math.min(1, dt * 2.5f);
            float grip = c.drifting ? 2.3f : 10;
            lat *= (float) Math.exp(-grip * dt);
            c.vx = fwd * fx - lat * fy;
            c.vy = fwd * fy + lat * fx;
            float sp = Math.min(1, Math.abs(fwd) / 200);
            float turn = c.steer * 2.7f * sp * (c.drifting ? 1.3f : 1) * (fwd < 0 ? -1 : 1);
            if (c.spinT > 0) turn += (float) Math.sin(c.spinT * 25) * 1.5f;
            c.a = wrap(c.a + turn * dt);
            c.x += c.vx * dt; c.y += c.vy * dt;
            c.boostT = Math.max(0, c.boostT - dt);
            c.slowT = Math.max(0, c.slowT - dt);
            c.spinT = Math.max(0, c.spinT - dt);
            c.starT = Math.max(0, c.starT - dt);
            c.padCD = Math.max(0, c.padCD - dt);
            c.bumpCD = Math.max(0, c.bumpCD - dt);
            c.sq = Math.max(0, c.sq - dt / 0.35f);
            c.itemShow = Math.max(0, c.itemShow - dt);
            if (c.shieldT > 0) { c.shieldT -= dt; if (c.shieldT <= 0) c.shieldT = 0; }
            locate(c);
            // 轮胎印 + 漂移火花
            float bxw = c.x - fx * 20, byw = c.y - fy * 20;
            boolean marks = c.drifting || Math.abs(lat) > 110 || (brk && fwd > 200);
            for (int w = 0; w < 2; w++) {
                float sd = w == 0 ? -17 : 17;
                float wx = bxw - fy * sd, wy = byw + fx * sd;
                if (marks && c.hasPrev) {
                    float ddx = wx - c.pwx[w], ddy = wy - c.pwy[w];
                    if (ddx * ddx + ddy * ddy > 36) {
                        addSkid(c.pwx[w], c.pwy[w], wx, wy);
                        c.pwx[w] = wx; c.pwy[w] = wy;
                    }
                } else { c.pwx[w] = wx; c.pwy[w] = wy; }
            }
            c.hasPrev = true;
            if (c.drifting && random.nextFloat() < 0.6f) {
                int col = c.driftT > 0.9f ? Color.rgb(255, 152, 0) : Color.rgb(100, 181, 246);
                spark(bxw + (random.nextFloat() - 0.5f) * 30, byw + (random.nextFloat() - 0.5f) * 30, col, 120, 5);
            }
            if (boost && random.nextFloat() < 0.5f) spark(c.x - fx * 36, c.y - fy * 36, Color.rgb(255, 213, 79), 80, 6);
            c.dustT -= dt;
            if (c.offTrack && Math.abs(fwd) > 120 && c.dustT <= 0) { c.dustT = 0.06f; spark(bxw, byw, darker(GROUND[track], 0.8f), 60, 9); }
        }

        private void locate(Car c) {
            int best = c.idx;
            float bd = Float.MAX_VALUE;
            for (int k = -14; k <= 40; k++) {
                int i = ((c.idx + k) % N + N) % N;
                float dx = c.x - T.x[i], dy = c.y - T.y[i], d = dx * dx + dy * dy;
                if (d < bd) { bd = d; best = i; }
            }
            if (bd > (HW * 2.5f) * (HW * 2.5f)) {   // 跑丢了：全赛道找一遍
                for (int i = 0; i < N; i++) {
                    float dx = c.x - T.x[i], dy = c.y - T.y[i], d = dx * dx + dy * dy;
                    if (d < bd) { bd = d; best = i; }
                }
            }
            int delta = best - c.idx;
            if (delta > N / 2) delta -= N;
            if (delta < -N / 2) delta += N;
            c.prog += delta;
            c.idx = best;
            float off = (c.x - T.x[best]) * T.nx[best] + (c.y - T.y[best]) * T.ny[best];
            c.offTrack = Math.abs(off) > HW + 8;
            float wall = wallOff();
            if (Math.abs(off) > wall) {   // 轮胎墙：推回来，往外的速度弹掉
                float sg = Math.signum(off), push = Math.abs(off) - wall;
                c.x -= T.nx[best] * sg * push; c.y -= T.ny[best] * sg * push;
                float vn = c.vx * T.nx[best] + c.vy * T.ny[best];
                if (vn * sg > 0) {
                    c.vx -= T.nx[best] * vn * 1.4f; c.vy -= T.ny[best] * vn * 1.4f;
                    if (Math.abs(vn) > 140 && c.bumpCD <= 0) {
                        c.bumpCD = 0.4f; c.sq = 1;
                        if (c.human >= 0) { sound(Sfx.BUMP); shake = Math.max(shake, 0.15f); }
                    }
                }
            }
            // 圈数
            int lap = (int) Math.floor(c.prog / N);
            if (lap > c.lapShown && lap >= 1) {
                c.lapShown = lap;
                if (lap >= LAPS && !c.finished) finishCar(c);
                else if (c.human >= 0) {
                    if (lap == LAPS - 1) { pop(c, "最后一圈！", Color.rgb(255, 213, 79)); sound(Sfx.FINAL); }
                    else { pop(c, "第 " + (lap + 1) + " 圈", Color.WHITE); sound(Sfx.LAP); }
                }
            }
        }

        private void finishCar(Car c) {
            c.finished = true;
            c.finishT = raceT;
            c.place = ++finishedCount;
            c.drifting = false;
            if (c.human >= 0) {
                sound(Sfx.FINISH);
                pop(c, c.place == 1 ? "冠军！" : "第 " + c.place + " 名！", Color.rgb(255, 213, 79));
                for (int i = 0; i < 30; i++) spark(c.x, c.y, AI_COLORS[i % AI_COLORS.length], 420, 9);
                boolean all = true;
                for (int i = 0; i < humanCount; i++) if (!humans[i].finished) all = false;
                if (all) endT = 2.6f;
            }
        }

        private void collideCars() {
            int n = cars.size();
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++) {
                    Car a = cars.get(i), b = cars.get(j);
                    float dx = b.x - a.x, dy = b.y - a.y, d2 = dx * dx + dy * dy, min = CAR_R * 2;
                    if (d2 >= min * min || d2 < 0.01f) continue;
                    float d = (float) Math.sqrt(d2), nx = dx / d, ny = dy / d, ov = (min - d) / 2;
                    a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
                    float vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                    if (vn < 0) {
                        float imp = -vn * 0.7f;
                        a.vx -= nx * imp; a.vy -= ny * imp; b.vx += nx * imp; b.vy += ny * imp;
                        if (imp > 50) {
                            a.sq = Math.max(a.sq, 0.7f); b.sq = Math.max(b.sq, 0.7f);
                            if ((a.human >= 0 || b.human >= 0) && a.bumpCD <= 0 && b.bumpCD <= 0) { sound(Sfx.BUMP); a.bumpCD = b.bumpCD = 0.3f; }
                        }
                    }
                    if (a.starT > 0 && b.starT <= 0) knock(b);
                    else if (b.starT > 0 && a.starT <= 0) knock(a);
                }
        }

        /** 被闪亮星星撞到：转一圈、慢一下（有护盾就只把护盾撞破）。 */
        private void knock(Car c) {
            if (c.spinT > 0) return;
            if (c.shieldT > 0) { c.shieldT = 0; pop(c, "护盾破啦", Color.rgb(129, 212, 250)); sound(Sfx.BUBBLEPOP); c.spinT = 0.01f; return; }
            c.spinT = c.spinMax = 0.8f; c.slowT = 0.8f; c.vx *= 0.5f; c.vy *= 0.5f;
            for (int i = 0; i < 8; i++) spark(c.x, c.y, Color.rgb(255, 241, 118), 260, 7);
            if (c.human >= 0) sound(Sfx.SPIN);
        }

        private void interact(Car c, float dt) {
            // 加速带
            for (Pad p : pads) {
                float dx = c.x - p.x, dy = c.y - p.y, ca = (float) Math.cos(p.a), sa = (float) Math.sin(p.a);
                float u = dx * ca + dy * sa, v = -dx * sa + dy * ca;
                if (Math.abs(u) < 55 && Math.abs(v) < 60) {
                    if (c.padCD <= 0) {
                        c.padCD = 0.6f;
                        if (c.human >= 0) { sound(Sfx.BOOST); pop(c, "冲呀！", Color.rgb(255, 213, 79)); }
                    }
                    c.boostT = Math.max(c.boostT, 1.2f);
                }
            }
            // 问号盒子
            for (Box b : boxes) {
                if (b.respawn > 0) continue;
                float dx = c.x - b.x, dy = c.y - b.y;
                if (dx * dx + dy * dy < 46 * 46) {
                    b.respawn = 3.0f;
                    for (int i = 0; i < 10; i++) spark(b.x, b.y, AI_COLORS[i % AI_COLORS.length], 300, 7);
                    if (c.item == NONE && c.itemRoll <= 0) {
                        c.itemRoll = 0.9f;
                        c.item = pickItem(c);
                        if (c.human >= 0) sound(Sfx.ITEM);
                    }
                }
            }
            // 道具转完马上生效
            if (c.itemRoll > 0) {
                c.itemRoll -= dt;
                if (c.itemRoll <= 0) { useItem(c); c.item = NONE; }
            }
            // 蜂蜜
            for (int i = honeys.size() - 1; i >= 0; i--) {
                Honey h = honeys.get(i);
                if (h.owner == c && h.age < 1.2f) continue;
                float dx = c.x - h.x, dy = c.y - h.y;
                if (dx * dx + dy * dy > 44 * 44) continue;
                honeys.remove(i);
                for (int k = 0; k < 10; k++) spark(h.x, h.y, Color.rgb(255, 179, 0), 220, 9);
                if (c.starT > 0) continue;
                if (c.shieldT > 0) { c.shieldT = 0; pop(c, "护盾挡住啦", Color.rgb(129, 212, 250)); if (c.human >= 0) sound(Sfx.BUBBLEPOP); continue; }
                c.slowT = 1.3f; c.spinT = c.spinMax = 0.7f; c.vx *= 0.5f; c.vy *= 0.5f;
                if (c.human >= 0) { pop(c, "黏糊糊！", Color.rgb(255, 202, 40)); sound(Sfx.SPLAT); }
            }
        }

        private int pickItem(Car c) {
            float p = cars.size() > 1 ? (c.rank - 1) / (float) (cars.size() - 1) : 0;   // 0 = 第一名
            float r = random.nextFloat();
            float star = 0.15f + 0.5f * p, honey = 0.45f * (1 - p);
            if (r < star) return STAR;
            if (r < star + honey) return (baby && c.human < 0) ? BUBBLE : HONEY;
            return BUBBLE;
        }

        private void useItem(Car c) {
            c.itemShow = 0.8f;
            c.lastItem = c.item;
            switch (c.item) {
                case BUBBLE:
                    c.shieldT = 10;
                    if (c.human >= 0) { pop(c, "泡泡护盾！", Color.rgb(129, 212, 250)); sound(Sfx.BUBBLE); }
                    break;
                case STAR:
                    c.starT = 3; c.boostT = Math.max(c.boostT, 3);
                    if (c.human >= 0) { pop(c, "闪亮星星！", Color.rgb(255, 241, 118)); sound(Sfx.STAR); }
                    break;
                case HONEY: {
                    Honey h = new Honey();
                    h.x = c.x - (float) Math.cos(c.a) * 60; h.y = c.y - (float) Math.sin(c.a) * 60; h.owner = c;
                    if (honeys.size() > 14) honeys.remove(0);
                    honeys.add(h);
                    if (c.human >= 0) { pop(c, "丢下蜂蜜！", Color.rgb(255, 202, 40)); sound(Sfx.DROP); }
                    break;
                }
            }
        }

        private void rank() {
            int n = cars.size();
            for (int i = 0; i < n; i++) order[i] = cars.get(i);
            for (int i = 1; i < n; i++) {   // 插入排序：已完赛的按名次，其余按进度
                Car c = order[i];
                int j = i - 1;
                while (j >= 0 && ahead(c, order[j])) { order[j + 1] = order[j]; j--; }
                order[j + 1] = c;
            }
            for (int i = 0; i < n; i++) order[i].rank = i + 1;
            // 电脑的“橡皮筋”：别把小朋友甩太远，也别被甩太远
            float hp = humans[0].prog;
            if (humanCount > 1) hp = Math.max(hp, humans[1].prog);
            for (Car c : cars) {
                if (c.human >= 0) continue;
                float d = c.prog - hp;
                float want = 1;
                if (baby) { if (d > 0) want = 0.85f; }
                else if (d > N * 0.12f) want = 0.9f;
                else if (d < -N * 0.15f) want = 1.07f;
                c.rubber += (want - c.rubber) * 0.02f;
            }
        }

        private static boolean ahead(Car a, Car b) {
            if (a.finished || b.finished) {
                if (a.finished && b.finished) return a.place < b.place;
                return a.finished;
            }
            return a.prog > b.prog;
        }

        /** 同屏模式：落后太远的那辆车被传送到前面那辆后面。 */
        private void sharedCatchUp(float dt) {
            if (mode != SHARED || humanCount < 2) return;
            Car a = humans[0], b = humans[1];
            float d = (float) Math.hypot(a.x - b.x, a.y - b.y);
            if (d > 1300 && !a.finished && !b.finished) farT += dt; else farT = 0;
            if (farT > 1.2f) {
                farT = 0;
                Car lead = a.prog > b.prog ? a : b, back = lead == a ? b : a;
                int idx = ((lead.idx - 12) % N + N) % N;
                for (int i = 0; i < 12; i++) spark(back.x, back.y, Color.WHITE, 260, 9);
                back.x = T.x[idx] + T.nx[idx] * 40; back.y = T.y[idx] + T.ny[idx] * 40;
                back.a = T.head[idx]; back.vx = back.vy = 0; back.prog = lead.prog - 12; back.idx = idx; back.hasPrev = false;
                for (int i = 0; i < 12; i++) spark(back.x, back.y, Color.WHITE, 260, 9);
                pop(back, "跟上啦！", Color.WHITE);
            }
        }

        private void updateCams(float dt) {
            for (int i = 0; i < humanCount; i++) {
                Car c = humans[i];
                Cam cm = cams[i];
                float tx = c.x + (float) Math.cos(c.a) * 120, ty = c.y + (float) Math.sin(c.a) * 120;
                cm.x += (tx - cm.x) * Math.min(1, dt * 5);
                cm.y += (ty - cm.y) * Math.min(1, dt * 5);
                cm.a = wrap(cm.a + wrap(c.a - cm.a) * Math.min(1, dt * 3.2f));   // 镜头角度缓动跟着车头
            }
            if (humanCount > 1) {
                Car a = humans[0], b = humans[1];
                float mx = (a.x + b.x) / 2, my = (a.y + b.y) / 2;
                float z = Math.min(1500 / (Math.abs(a.x - b.x) + 700), 820 / (Math.abs(a.y - b.y) + 450));
                z = Math.max(0.42f, Math.min(0.9f, z));
                shared.x += (mx - shared.x) * Math.min(1, dt * 4);
                shared.y += (my - shared.y) * Math.min(1, dt * 4);
                shared.zoom += (z - shared.zoom) * Math.min(1, dt * 2);
            }
        }

        // ------------------------------------------------------------ 粒子

        private void addSkid(float x0, float y0, float x1, float y1) {
            int i = skHead;
            sk[i * 4] = x0; sk[i * 4 + 1] = y0; sk[i * 4 + 2] = x1; sk[i * 4 + 3] = y1; skAge[i] = 0;
            skHead = (skHead + 1) % MAXSK;
            if (skCount < MAXSK) skCount++;
        }

        private void spark(float x, float y, int color, float sp, float size) {
            if (bits.size() > 260) return;
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            double a = random.nextFloat() * Math.PI * 2;
            float v = sp * (0.3f + random.nextFloat() * 0.7f);
            b.x = x; b.y = y; b.vx = (float) Math.cos(a) * v; b.vy = (float) Math.sin(a) * v;
            b.max = b.life = 0.35f + random.nextFloat() * 0.4f; b.color = color; b.size = size; b.star = size >= 9 && random.nextInt(3) == 0;
            bits.add(b);
        }

        private void pop(Car c, String s, int color) {
            if (c.human < 0) return;
            Pop p = new Pop(); p.x = c.x; p.y = c.y; p.s = s; p.color = color; p.size = 46; p.life = 1.1f;
            pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (state == TITLE) { drawTitle(c, w, h); drawCard(c, w, h); return; }
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake * s : 0;
            if (mode == SPLIT && humanCount > 1) {
                drawView(c, 0, 0, w / 2f, h, cams[0], true, shx);
                drawView(c, w / 2f, 0, w / 2f, h, cams[1], true, shx);
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawRect(w / 2f - 3 * s, 0, w / 2f + 3 * s, h, paint);
                drawPlayerHud(c, humans[0], 0, w / 2f, h);
                drawPlayerHud(c, humans[1], w / 2f, w / 2f, h);
                drawMinimap(c, W / 2 - 130, H - 200, 260);
            } else if (humanCount > 1) {
                drawView(c, 0, 0, w, h, shared, false, shx);
                drawPlayerHud(c, humans[0], 0, w / 2f, h);
                drawPlayerHud(c, humans[1], w / 2f, w / 2f, h);
                drawMinimap(c, 30, H - 210, 280);
            } else {
                drawView(c, 0, 0, w, h, cams[0], true, shx);
                drawPlayerHud(c, humans[0], 0, w, h);
                drawMinimap(c, 30, H - 210, 280);
            }
            drawCountdown(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 画一块视口：镜头跟车（可旋转让车头朝上），缩放后把世界画进去。 */
        private void drawView(Canvas c, float vx, float vy, float vw, float vh, Cam cam, boolean follow, float shx) {
            c.save();
            c.clipRect(vx, vy, vx + vw, vy + vh);
            paint.setColor(GROUND[track]);
            c.drawRect(vx, vy, vx + vw, vy + vh, paint);
            float zoom = follow ? (vw < getWidth() * 0.75f ? 0.92f : 1.12f) : cam.zoom;
            float rot = follow ? (float) Math.toDegrees(-Math.PI / 2 - cam.a) : 0;
            c.translate(vx + vw / 2 + shx, vy + vh * (follow ? 0.6f : 0.5f));
            c.scale(s * zoom, s * zoom);
            c.rotate(rot);
            c.translate(-cam.x, -cam.y);
            if (bmp != null) {
                c.save();
                c.scale(1 / TS, 1 / TS);
                c.drawBitmap(bmp, 0, 0, bmpPaint);
                c.restore();
            } else {   // 万一位图申请失败：直接画路面
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(HW * 2);
                paint.setColor(ROAD[track]);
                c.drawPath(T.path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawWorld(c, rot);
            c.restore();
        }

        private void drawWorld(Canvas c, float rot) {
            // 轮胎印
            paint.setStrokeWidth(8);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < skCount; i++) {
                float age = skAge[i];
                if (age > 7) continue;
                int al = (int) (90 * (age < 5 ? 1 : 1 - (age - 5) / 2));
                paint.setColor(Color.argb(al, 30, 30, 30));
                c.drawLine(sk[i * 4], sk[i * 4 + 1], sk[i * 4 + 2], sk[i * 4 + 3], paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            // 加速带：一闪一闪往前的箭头
            for (Pad p : pads) {
                c.save();
                c.translate(p.x, p.y);
                c.rotate((float) Math.toDegrees(p.a));
                paint.setColor(Color.rgb(255, 143, 0));
                rect.set(-55, -55, 55, 55);
                c.drawRoundRect(rect, 14, 14, paint);
                for (int k = 0; k < 3; k++) {
                    float ph = (time * 2.5f - k * 0.33f) % 1;
                    if (ph < 0) ph += 1;
                    paint.setColor(Color.argb(140 + (int) (115 * ph), 255, 241, 118));
                    float xx = -34 + k * 26;
                    path.reset();
                    path.moveTo(xx, -36); path.lineTo(xx + 22, 0); path.lineTo(xx, 36); path.lineTo(xx - 10, 36); path.lineTo(xx + 12, 0); path.lineTo(xx - 10, -36); path.close();
                    c.drawPath(path, paint);
                }
                c.restore();
            }
            // 蜂蜜
            for (Honey h : honeys) {
                float k = easeOutBack(clamp01(h.age / 0.3f));
                paint.setColor(Color.rgb(255, 160, 0));
                c.drawCircle(h.x, h.y, 34 * k, paint);
                c.drawCircle(h.x + 22 * k, h.y + 14 * k, 16 * k, paint);
                c.drawCircle(h.x - 20 * k, h.y + 18 * k, 13 * k, paint);
                paint.setColor(Color.rgb(255, 202, 40));
                c.drawCircle(h.x - 4, h.y - 4, 24 * k, paint);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(h.x - 12 * k, h.y - 12 * k, 7 * k, paint);
            }
            // 问号盒子
            for (Box b : boxes) {
                float k = b.respawn > 0 ? (b.respawn < 0.4f ? easeOutBack(1 - b.respawn / 0.4f) : 0) : 1;
                if (k <= 0.01f) continue;
                float bob = (float) Math.sin(time * 3 + b.x) * 4;
                c.save();
                c.translate(b.x, b.y + bob);
                paint.setColor(Color.argb(50, 0, 0, 0));
                c.drawCircle(6, 10, 26 * k, paint);
                c.rotate(time * 60 % 360);
                c.scale(k, k);
                int hue = (int) (time * 2) % AI_COLORS.length;
                paint.setColor(AI_COLORS[hue]);
                rect.set(-26, -26, 26, 26);
                c.drawRoundRect(rect, 9, 9, paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                rect.set(-20, -20, 20, 20);
                c.drawRoundRect(rect, 7, 7, paint);
                c.restore();
                c.save();
                c.translate(b.x, b.y + bob);
                c.rotate(-rot);
                text.setTextSize(36 * k);
                text.setColor(Color.WHITE);
                c.drawText("?", 0, 13 * k, text);
                c.restore();
            }
            // 车
            for (Car car : cars) drawCar(c, car);
            // 粒子
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 3);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", b.x, b.y + b.size, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(b.x, b.y, b.size * (0.4f + 0.6f * b.life / b.max), paint);
                }
            }
            // 飘字：始终正着朝向屏幕
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                c.save();
                c.translate(p.x, p.y);
                c.rotate(-rot);
                c.translate(0, -80 - 70 * easeOutCubic(t));
                c.scale(k, k);
                text.setTextSize(p.size);
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, 3, 3, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, 0, 0, text);
                c.restore();
            }
        }

        private void drawCar(Canvas c, Car car) {
            float spin = car.spinT > 0 ? 360 * 2 * easeOutCubic(1 - car.spinT / car.spinMax) : 0;
            float sq = (float) Math.sin((1 - car.sq) * Math.PI * 2) * car.sq * 0.18f;
            c.save();
            c.translate(car.x, car.y);
            c.rotate((float) Math.toDegrees(car.a) + spin);
            c.scale(1 + sq, 1 - sq);
            float fwd = fwdSpeed(car);
            drawKart(c, car.color, car.boostT > 0, car.starT > 0, car.drifting ? car.steer * 10 : 0, fwd);
            c.restore();
            if (car.shieldT > 0) {   // 泡泡护盾
                boolean blink = car.shieldT < 2 && ((int) (time * 8)) % 2 == 0;
                paint.setColor(Color.argb(blink ? 40 : 90, 129, 212, 250));
                c.drawCircle(car.x, car.y, 50 + 3 * (float) Math.sin(time * 6), paint);
                paint.setColor(Color.argb(blink ? 80 : 180, 255, 255, 255));
                c.drawCircle(car.x - 20, car.y - 20, 8, paint);
            }
            // 玩家车头上的小标记
            if (car.human >= 0 && humanCount > 1) {
                paint.setColor(car.color);
                c.drawCircle(car.x, car.y, 8, paint);
            }
        }

        /** 卡丁车（车头朝 +x）。 */
        private void drawKart(Canvas c, int color, boolean boost, boolean star, float tilt, float fwd) {
            if (star) {   // 闪亮星星：彩色光圈
                int col = AI_COLORS[(int) (time * 12) % AI_COLORS.length];
                paint.setColor((col & 0x00FFFFFF) | (110 << 24));
                c.drawCircle(0, 0, 50, paint);
            }
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(-30 + 6, -20 + 8, 32 + 6, 20 + 8);
            c.drawRoundRect(rect, 14, 14, paint);
            if (boost) {   // 尾焰
                float fl = 18 + 10 * (float) Math.sin(time * 40);
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset(); path.moveTo(-30, -9); path.lineTo(-30 - fl, 0); path.lineTo(-30, 9); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.rgb(255, 241, 118));
                path.reset(); path.moveTo(-30, -5); path.lineTo(-30 - fl * 0.6f, 0); path.lineTo(-30, 5); path.close();
                c.drawPath(path, paint);
            }
            // 轮子
            paint.setColor(Color.rgb(38, 50, 56));
            float wr = fwd * 0.02f;
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sy = -1; sy <= 1; sy += 2) {
                    c.save();
                    c.translate(sx * 18, sy * 19);
                    if (sx > 0) c.rotate(tilt * 2);
                    rect.set(-9, -6, 9, 6);
                    c.drawRoundRect(rect, 3, 3, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    float st = ((time * 4 + wr) % 1) * 18 - 9;
                    c.drawRect(st - 1, -6, st + 1, 6, paint);
                    paint.setColor(Color.rgb(38, 50, 56));
                    c.restore();
                }
            // 车身
            int dark = darker(color, 0.75f);
            paint.setColor(dark);
            rect.set(-30, -16, 30, 16);
            c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(color);
            rect.set(-28, -14, 28, 11);
            c.drawRoundRect(rect, 11, 11, paint);
            // 车头 + 尾翼
            paint.setColor(dark);
            rect.set(18, -10, 34, 10);
            c.drawRoundRect(rect, 8, 8, paint);
            rect.set(-34, -21, -26, 21);
            c.drawRoundRect(rect, 4, 4, paint);
            // 车手头盔
            paint.setColor(Color.WHITE);
            c.drawCircle(-4, 0, 11, paint);
            paint.setColor(Color.rgb(66, 66, 66));
            rect.set(0, -7, 10, 7);
            c.drawRoundRect(rect, 4, 4, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(-8, -4, 3, paint);
        }

        private void drawMinimap(Canvas c, float mx, float my, float size) {
            float k = size / WORLD_W;
            c.save();
            c.translate(X(mx), Y(my));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(150, 150, WORLD_W - 150, WORLD_H - 150);
            c.drawRoundRect(rect, 200, 200, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(110);
            paint.setColor(Color.argb(220, 255, 255, 255));
            c.drawPath(T.path, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = cars.size() - 1; i >= 0; i--) {
                Car car = cars.get(i);
                float r = car.human >= 0 ? 110 : 75;
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawCircle(car.x, car.y, r + 20, paint);
                paint.setColor(car.color);
                c.drawCircle(car.x, car.y, r, paint);
            }
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private static String fmtTime(float t) {
            int ds = (int) (t * 10);
            int m = ds / 600, sec = ds / 10 % 60, d = ds % 10;
            return m + ":" + (sec < 10 ? "0" : "") + sec + "." + d;
        }

        /** 每个玩家自己的 HUD：名次、圈数、道具格（屏幕像素坐标，vx/vw 是这块视口）。 */
        private void drawPlayerHud(Canvas c, Car car, float vx, float vw, float h) {
            float size = 38 * s, cy = Y(64), gap = size * 0.45f;
            float left = vx + 26 * s;
            String tag = humanCount > 1 ? car.name + " " : "";
            int place = car.finished ? car.place : car.rank;
            String ps = tag + "第 " + place + " 名";
            float wp = Math.max(pw(tag + "第 8 名", size), pw(ps, size));
            pill(c, left + wp / 2, cy, ps, size, car.color, 1, wp);
            int lap = Math.max(1, Math.min(LAPS, car.lapShown + 1));
            String ls = "圈 " + lap + "/" + LAPS;
            float wl = pw("圈 8/8", size);
            pill(c, left + wp + gap + wl / 2, cy, ls, size, Color.WHITE, 1, wl);
            if (humanCount == 1) {
                String ts = "⏱ " + fmtTime(raceT);
                float wt = pw("⏱ 88:88.8", size);
                pill(c, left + wp + wl + gap * 2 + wt / 2, cy, ts, size, Color.rgb(255, 224, 130), 1, wt);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size * 0.8f);
                pill(c, left + wb / 2, cy + size * 1.9f, bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wb);
            }
            // 道具格
            float bs = 96 * s, bx = vx + vw - 26 * s - bs, by = Y(24);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(bx, by, bx + bs, by + bs);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            int show = NONE;
            float k = 1;
            if (car.itemRoll > 0) { show = 1 + (int) (time * 14) % 3; }
            else if (car.itemShow > 0) {
                show = car.lastItem;
                k = 1 + 0.25f * (float) Math.sin(clamp01(1 - car.itemShow / 0.8f) * Math.PI);
            }
            if (show != NONE) {
                c.save();
                c.translate(bx + bs / 2, by + bs / 2);
                c.scale(k * s, k * s);
                drawItemIcon(c, show);
                c.restore();
            }
            // 掉头提示
            if (car.wrongT > 1 && !car.finished) {
                float pk = 1 + 0.08f * (float) Math.sin(time * 8);
                pill(c, vx + vw / 2, Y(260), "↺ 掉头啦", 54 * s * pk, Color.rgb(255, 213, 79), 1, 0);
            }
            // 完赛横幅
            if (car.finished && state == PLAY) {
                float t = clamp01((raceT - car.finishT) / 0.5f);
                float e = easeOutBack(t);
                c.save();
                c.scale(e, e, vx + vw / 2, Y(300));
                pill(c, vx + vw / 2, Y(300), car.place == 1 ? "🏆 冠军！" : "第 " + car.place + " 名！", 70 * s, Color.rgb(255, 213, 79), 1, 0);
                c.restore();
            }
        }

        private void drawItemIcon(Canvas c, int item) {
            if (item == BUBBLE) {
                paint.setColor(Color.argb(200, 129, 212, 250));
                c.drawCircle(0, 0, 32, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-11, -11, 8, paint);
            } else if (item == STAR) {
                text.setTextSize(70);
                text.setColor(Color.rgb(255, 235, 59));
                c.drawText("★", 0, 24, text);
            } else {
                paint.setColor(Color.rgb(255, 160, 0));
                c.drawCircle(0, 6, 28, paint);
                paint.setColor(Color.rgb(255, 202, 40));
                c.drawCircle(-3, 2, 20, paint);
                rect.set(-14, -34, 14, -18);
                paint.setColor(Color.rgb(141, 110, 99));
                c.drawRoundRect(rect, 5, 5, paint);
            }
        }

        private void drawCountdown(Canvas c, int w, int h) {
            if (state != PLAY) return;
            String str = null;
            float k = 1, al = 1;
            if (countT > 0 && countT <= 3) {
                str = String.valueOf((int) Math.ceil(countT));
                float f = 1 - countPulse;
                k = 0.5f + 0.5f * easeOutBack(clamp01(f * 3));
            } else if (countT <= 0 && raceT < 0.9f) {
                str = "出发！";
                k = easeOutBack(clamp01(raceT / 0.3f));
                al = 1 - clamp01((raceT - 0.5f) / 0.4f);
            }
            if (str == null) return;
            c.save();
            c.scale(k, k, w / 2f, h * 0.42f);
            text.setTextSize(200 * s);
            text.setColor(Color.argb((int) (140 * al), 0, 0, 0));
            c.drawText(str, w / 2f + 8 * s, h * 0.42f + 78 * s, text);
            text.setColor((str.length() > 1 ? Color.rgb(178, 255, 89) : Color.rgb(255, 213, 79)) & 0x00FFFFFF | ((int) (255 * al) << 24));
            c.drawText(str, w / 2f, h * 0.42f + 70 * s, text);
            c.restore();
            // 起跑灯
            if (countT > 0) {
                for (int i = 0; i < 3; i++) {
                    boolean on = countT <= 3 - i;
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(X(W / 2 - 90 + i * 90), Y(150), 36 * s, paint);
                    paint.setColor(on ? Color.rgb(255, 82, 82) : Color.rgb(66, 66, 66));
                    c.drawCircle(X(W / 2 - 90 + i * 90), Y(150), 28 * s, paint);
                }
            }
        }

        // ------------------------------------------------------------ 开始画面和卡片

        private void drawTitle(Canvas c, int w, int h) {
            Track tr = tracks[track];
            paint.setColor(GROUND[track]);
            c.drawRect(0, 0, w, h, paint);
            // 大大的赛道预览 + 小车自己绕圈
            float k = 0.36f;
            c.save();
            c.translate(X(W / 2 - WORLD_W * k / 2), Y(H / 2 - WORLD_H * k / 2 + 30));
            c.scale(s * k, s * k);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(HW * 2 + 36);
            paint.setColor(Color.rgb(229, 57, 53));
            c.drawPath(tr.path, paint);
            paint.setStrokeWidth(HW * 2);
            paint.setColor(ROAD[track]);
            c.drawPath(tr.path, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 6; i++) {
                float ph = (time * (40 + i * 4) + i * 22) % N;
                int a = (int) ph, b = (a + 1) % N;
                float f = ph - a;
                float x = tr.x[a] + (tr.x[b] - tr.x[a]) * f, y = tr.y[a] + (tr.y[b] - tr.y[a]) * f;
                float lat = (i % 2 == 0 ? -50 : 50);
                x += tr.nx[a] * lat; y += tr.ny[a] * lat;
                c.save();
                c.translate(x, y);
                c.rotate((float) Math.toDegrees(tr.head[a]));
                c.scale(2.2f, 2.2f);
                drawKart(c, i == 0 ? P1_COLOR : AI_COLORS[(i - 1) % AI_COLORS.length], false, false, 0, 300);
                c.restore();
            }
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.66f, cx = w / 2f, cy = h * 0.52f, rad = h * 0.04f;
            if (state == OVER) { cw = w * 0.62f; ch = h * 0.78f; cy = h * 0.5f; }
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 33, 40, 66));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            if (state == OVER) { drawPodium(c, cx, y, cw, ch, h); c.restore(); return; }
            String title, sub, sel = null, info = null, l1, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE && menuStep == 0) {
                title = "小车大赛"; sub = LAPS + " 圈定胜负，看谁先冲过终点！";
                sel = MODE_NAMES[mode];
                info = mode == SOLO ? "和 5 辆电脑小车一起比赛" : "遥控器 = 1P（黄车）· 手柄 = 2P（蓝车）";
                l1 = "◀ ▶ 转弯 · OK / ▲ 踩油门 · ▼ 刹车";
                hint = "按 OK 选赛道";
            } else if (state == TITLE) {
                title = "选赛道"; sub = MODE_NAMES[mode] + "　·　返回 = 换模式";
                sel = TRACK_NAMES[track];
                int bp = prefs.getInt("place_" + track + sfx_, 99), bt = prefs.getInt("time_" + track + sfx_, 0);
                info = bp == 99 ? "还没有比过哦" : "最好成绩：第 " + bp + " 名" + (bt > 0 ? " · " + fmtTime(bt / 1000f) : "");
                l1 = "高速转弯按住方向会漂移，漂得久松开小加速";
                hint = "按 OK 开始比赛";
            } else {
                title = "暂停"; sub = MODE_NAMES[mode] + " · " + TRACK_NAMES[track];
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.16f, text);
            text.setColor(Color.rgb(255, 224, 130));
            text.setTextSize(h * 0.036f);
            c.drawText(sub, cx, y + ch * 0.27f, text);
            if (sel != null) {
                float k = 1 + 0.1f * (float) Math.sin(menuPulse * Math.PI);
                c.save();
                c.scale(k, k, cx, y + ch * 0.4f);
                paint.setColor(Color.argb(60, 255, 255, 255));
                rect.set(cx - cw * 0.34f, y + ch * 0.34f, cx + cw * 0.34f, y + ch * 0.46f);
                c.drawRoundRect(rect, ch * 0.06f, ch * 0.06f, paint);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText("◀  " + sel + "  ▶", cx, y + ch * 0.42f, text);
                c.restore();
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            if (info != null) c.drawText(info, cx, y + ch * 0.54f, text);
            c.drawText(l1, cx, y + ch * (sel != null ? 0.63f : 0.45f), text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.74f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.89f, text);
            c.restore();
        }

        /** 结算：领奖台从下面一个个弹起来，前三名的小车站在上面。 */
        private void drawPodium(Canvas c, float cx, float y, float cw, float ch, int h) {
            Car me = humans[0];
            int best = me.place;
            if (humanCount > 1) best = Math.min(best, humans[1].place);
            String title;
            if (humanCount > 1) title = "1P 第 " + humans[0].place + " 名 · 2P 第 " + humans[1].place + " 名";
            else title = best == 1 ? "冠军！太厉害啦！" : best <= 3 ? "第 " + best + " 名，上领奖台啦！" : "第 " + best + " 名，跑完全程真棒！";
            text.setColor(best <= 3 ? Color.rgb(255, 213, 79) : Color.WHITE);
            text.setTextSize(h * (humanCount > 1 ? 0.06f : 0.07f));
            c.drawText(title, cx, y + ch * 0.13f, text);
            text.setColor(Color.rgb(255, 224, 130));
            text.setTextSize(h * 0.034f);
            String sub = TRACK_NAMES[track] + " · 用时 " + fmtTime(me.finished ? me.finishT : raceT) + (newRecord ? " · 新纪录！" : "");
            c.drawText(sub, cx, y + ch * 0.21f, text);
            // 前三名
            Car[] top = new Car[3];
            for (Car car : cars) if (car.place >= 1 && car.place <= 3) top[car.place - 1] = car;
            float baseY = y + ch * 0.74f, bw = cw * 0.2f;
            int[] slot = {1, 0, 2};   // 第 2、1、3 名从左到右
            float[] hts = {ch * 0.26f, ch * 0.19f, ch * 0.14f};
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(207, 216, 220), Color.rgb(255, 171, 145)};
            for (int si = 0; si < 3; si++) {
                int pl = slot[si];
                float delay = pl == 0 ? 0.5f : pl == 1 ? 0.25f : 0f;
                float tt = clamp01((podT - delay) / 0.5f);
                float e = easeOutBack(tt);
                float bx = cx + (si - 1) * bw * 1.12f;
                float bh = hts[pl] * e;
                paint.setColor(cols[pl]);
                rect.set(bx - bw / 2, baseY - bh, bx + bw / 2, baseY);
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                if (tt > 0.3f) {
                    text.setColor(Color.argb(200, 60, 60, 60));
                    text.setTextSize(h * 0.05f);
                    c.drawText(String.valueOf(pl + 1), bx, baseY - bh + h * 0.06f, text);
                }
                Car car = top[pl];
                if (car != null && tt > 0.6f) {
                    float hop = (float) Math.abs(Math.sin(podT * 4 + pl)) * (pl == 0 ? 14 : 6) * s;
                    float ap = easeOutBack(clamp01((tt - 0.6f) / 0.4f));
                    c.save();
                    c.translate(bx, baseY - bh - 34 * s - hop);
                    c.scale(1.5f * s * ap, 1.5f * s * ap);
                    c.rotate(-90);
                    drawKart(c, car.color, false, pl == 0, 0, 0);
                    c.restore();
                    text.setTextSize(h * 0.032f);
                    text.setColor(car.human >= 0 ? car.color : Color.WHITE);
                    c.drawText(car.name, bx, baseY + h * 0.045f, text);
                }
            }
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.042f);
            c.drawText("按 OK 再比一场 · 返回 = 换赛道", cx, y + ch * 0.93f, text);
        }
    }
}
