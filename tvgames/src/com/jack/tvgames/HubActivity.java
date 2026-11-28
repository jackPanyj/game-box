package com.jack.tvgames;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * 小游戏盒子：把自制的小游戏按「动作」「益智」两类排成两行，方向键选、OK 进入。
 * 各个游戏自己不再出现在桌面上，只从这里进。
 */
public class HubActivity extends Activity {
    private HubView hub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hub = new HubView(this);
        setContentView(hub);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hub.onReturn();
    }

    @Override
    protected void onPause() {
        super.onPause();
        hub.hidden = true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish();
            return true;
        }
        if (hub.key(keyCode, event.getRepeatCount())) return true;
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
            if (dir != padDir) { if (dir >= 0) hub.key(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static final class Game {
        final String pkg, cls, name, desc;
        Drawable banner;
        boolean installed;
        float k = 1, appear;   // 当前缩放、出场进度
        Game(String pkg, String cls, String name, String desc) { this.pkg = pkg; this.cls = cls; this.name = name; this.desc = desc; }
    }

    static class HubView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final String[] ROW_NAMES = {"🏃  动作", "🧩  益智", "🎨  画画和音乐"};
        private final Game[][] rows = {
                {
                        new Game("com.jack.tvdino", ".DinoActivity", "小恐龙快跑", "跳过仙人掌和石头，空中还能二段跳"),
                        new Game("com.jack.tvmole", ".MoleActivity", "打地鼠", "60 秒敲地鼠，金地鼠加时间，别敲小兔子"),
                        new Game("com.jack.tvcatch", ".CatchActivity", "接水果", "左右移动篮子接水果，躲开炸弹"),
                        new Game("com.jack.tvsnake", ".SnakeActivity", "贪吃蛇", "吃得越多越长，别撞到自己"),
                        new Game("com.jack.tvbreakout", ".BreakoutActivity", "打砖块", "用挡板把球弹回去，打碎所有砖块"),
                        new Game("com.jack.tvshooter", ".ShooterActivity", "星空战机", "驾驶战机打敌机，还有大首领"),
                        new Game("com.jack.tvtank", ".TankActivity", "小坦克保卫战", "保护基地，可以两个人一起玩"),
                },
                {
                        new Game("com.jack.tvmatch", ".MatchActivity", "消消乐", "交换相邻的水果，三个连成一线就消掉"),
                        new Game("com.jack.tvmemory", ".MemoryActivity", "记忆翻牌", "翻开卡片，找出一样的两张"),
                        new Game("com.jack.tvboxes", ".BoxesActivity", "推箱子", "把箱子推到圆点上，可以随时撤销"),
                        new Game("com.jack.tv2048", ".Game2048Activity", "2048", "一样的数字合在一起，凑出 2048"),
                        new Game("com.jack.tvblocks", ".BlocksActivity", "落方块", "拼满一行就消掉"),
                        new Game("com.jack.tvmines", ".MinesActivity", "扫雷", "看数字找出所有地雷"),
                },
                {
                        new Game("com.jack.tvcolor", ".ColorActivity", "涂色本", "8 张画随便涂，涂过的会自动保存"),
                        new Game("com.jack.tvpixel", ".PixelActivity", "像素画", "按数字涂色，也可以在空白画布上自由画"),
                        new Game("com.jack.tvpiano", ".PianoActivity", "小小钢琴", "自由弹，或者跟着亮起来的琴键学儿歌"),
                },
        };

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private Sfx sfx = new Sfx();
        private int row, col;
        private float hx, hy, hw = -1;     // 选框位置（缓动跟随）
        private float time, pressT = -1;   // pressT >= 0：正在“按下去”准备打开游戏
        boolean hidden;
        private boolean frameScheduled;
        private long lastFrame;
        private Shader bg;
        private int bgH = -1;

        HubView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hub", Context.MODE_PRIVATE);
            row = Math.min(rows.length - 1, prefs.getInt("row", 0));
            col = Math.min(rows[row].length - 1, prefs.getInt("col", 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            int most = 0;
            for (Game[] r : rows) most = Math.max(most, r.length);
            CW = Math.min(216, (1500 - (most - 1) * GAP) / most);
            CH = CW * 0.5625f;
            setFocusable(true);
            loadBanners();
        }

        private void loadBanners() {
            PackageManager pm = getContext().getPackageManager();
            for (Game[] r : rows)
                for (Game g : r) {
                    try {
                        pm.getApplicationInfo(g.pkg, 0);
                        g.installed = true;
                        Drawable d = pm.getApplicationBanner(g.pkg);
                        g.banner = d != null ? d : pm.getApplicationIcon(g.pkg);
                    } catch (PackageManager.NameNotFoundException e) {
                        g.installed = false;
                        g.banner = null;
                    }
                }
        }

        void onReturn() {
            hidden = false;
            pressT = -1;
            loadBanners();
            time = 0;   // 每次回来都重新播放出场动画
            for (Game[] r : rows) for (Game g : r) { g.appear = 0; g.k = 1; }
            lastFrame = 0;
            kick();
        }

        // ------------------------------------------------------------ 按键

        boolean key(int k, int repeat) {
            if (pressT >= 0) return true;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (col > 0) { col--; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (col < rows[row].length - 1) { col++; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (row > 0) { row--; col = Math.min(col, rows[row].length - 1); sound(Sfx.ROW); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (row < rows.length - 1) { row++; col = Math.min(col, rows[row].length - 1); sound(Sfx.ROW); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_SPACE:
                    if (repeat == 0) {
                        if (rows[row][col].installed) { pressT = 0; sound(Sfx.OPEN); }
                        else sound(Sfx.BUMP);
                    }
                    break;
                default:
                    return false;
            }
            prefs.edit().putInt("row", row).putInt("col", col).apply();
            kick();
            return true;
        }

        private void launch(Game g) {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.setClassName(g.pkg, g.pkg + g.cls);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
            } catch (Exception e) {
                pressT = -1;
                sound(Sfx.BUMP);
            }
        }

        private void sound(int id) { if (sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 动画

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
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            time += dt;
            int idx = 0;
            for (int r = 0; r < rows.length; r++)
                for (int c = 0; c < rows[r].length; c++, idx++) {
                    Game g = rows[r][c];
                    g.appear = Math.max(0, Math.min(1, (time - 0.05f * idx) / 0.5f));   // 一张接一张弹出来
                    float target = r == row && c == col ? 1.12f : 1f;
                    g.k += (target - g.k) * Math.min(1, dt * 12);                     // 放大缩小都是缓出
                }
            if (pressT >= 0) {
                pressT += dt;
                if (pressT >= 0.32f && pressT - dt < 0.32f) launch(rows[row][col]);
            }
            invalidate();
            kick();   // 选中卡片有呼吸光，界面显示时一直刷新；切走就停
        }

        // ------------------------------------------------------------ 绘制

        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }

        private float s, ox, oy, targetX, targetY;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private static final float GAP = 26;
        private float CW = 216, CH = 122;   // 按最长那一行的个数自动缩小，保证一行放得下
        private float cardX(int r, int c) { int n = rows[r].length; return (W - (n * CW + (n - 1) * GAP)) / 2 + c * (CW + GAP); }
        private float cardY(int r) { return 172 + r * 238; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(40, 53, 147), Color.rgb(74, 20, 140), Color.rgb(25, 30, 70)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;

            // 背景上慢慢飘的圆点
            for (int i = 0; i < 18; i++) {
                float px = (i * 263 % 1600) + (float) Math.sin(time * 0.3 + i) * 30;
                float py = (i * 149 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 25;
                paint.setColor(Color.argb(22, 255, 255, 255));
                c.drawCircle(X(px), Y(py), (20 + i % 5 * 14) * s, paint);
            }

            float head = easeOutCubic(Math.min(1, time / 0.5f));
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * head), 255, 255, 255));
            c.drawText("小游戏", X(80), Y(95 - 30 * (1 - head)), text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb((int) (170 * head), 255, 255, 255));
            c.drawText("方向键选择 · OK 开始 · 返回 回到桌面", X(300), Y(90 - 30 * (1 - head)), text);

            // 选框目标位置；hx/hy 缓动跟随
            targetX = cardX(row, col) + CW / 2;
            targetY = cardY(row) + CH / 2;
            if (hw < 0) { hx = targetX; hy = targetY; hw = 1; }
            hx += (targetX - hx) * 0.22f;
            hy += (targetY - hy) * 0.22f;

            for (int r = 0; r < rows.length; r++) {
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(34 * s);
                text.setColor(Color.argb((int) ((r == row ? 255 : 150) * head), 255, 255, 255));
                c.drawText(ROW_NAMES[r], X(cardX(r, 0)), Y(cardY(r) - 30), text);
            }
            // 选框（在卡片后面发光）
            float glow = 0.6f + 0.4f * (float) Math.sin(time * 3);
            Game sel = rows[row][col];
            float sk = sel.k;
            paint.setColor(Color.argb((int) (90 + 60 * glow), 255, 213, 79));
            rect.set(X(hx - CW / 2 * sk - 12), Y(hy - CH / 2 * sk - 12), X(hx + CW / 2 * sk + 12), Y(hy + CH / 2 * sk + 12));
            if (time > 0.3f) c.drawRoundRect(rect, 24 * s, 24 * s, paint);

            for (int r = 0; r < rows.length; r++)
                for (int col2 = 0; col2 < rows[r].length; col2++) drawCard(c, r, col2);

            // 底部：选中游戏的介绍
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(36 * s);
            text.setColor(Color.argb((int) (230 * head), 255, 255, 255));
            c.drawText(sel.installed ? sel.desc : "这个游戏还没装", X(W / 2), Y(872), text);

            if (pressT >= 0) {   // 打开游戏：屏幕渐暗
                float t = Math.min(1, pressT / 0.32f);
                paint.setColor(Color.argb((int) (255 * t * t), 10, 10, 30));
                c.drawRect(0, 0, w, h, paint);
            }
        }

        private void drawCard(Canvas c, int r, int ci) {
            Game g = rows[r][ci];
            float e = easeOutBack(g.appear);
            if (g.appear <= 0) return;
            float x = cardX(r, ci), y = cardY(r) + (1 - e) * 120;
            float k = g.k;
            boolean selected = r == row && ci == col;
            if (selected && pressT >= 0) {   // 按下去：先缩一下再弹大
                float p = Math.min(1, pressT / 0.32f);
                k *= p < 0.35f ? 1 - 0.1f * (p / 0.35f) : 0.9f + 0.35f * easeOutCubic((p - 0.35f) / 0.65f);
            }
            float cx = x + CW / 2, cy = y + CH / 2;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            // 影子
            paint.setColor(Color.argb(selected ? 110 : 60, 0, 0, 0));
            rect.set(X(x + 6), Y(y + 10), X(x + CW + 6), Y(y + CH + 10));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            // 横幅图
            c.save();
            rect.set(X(x), Y(y), X(x + CW), Y(y + CH));
            clip.reset();
            clip.addRoundRect(rect, 16 * s, 16 * s, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            if (g.banner != null) {
                g.banner.setBounds((int) X(x), (int) Y(y), (int) X(x + CW), (int) Y(y + CH));
                g.banner.setAlpha(255);
                g.banner.draw(c);
            } else {
                paint.setColor(Color.argb(80, 255, 255, 255));
                c.drawRect(rect, paint);
            }
            if (!selected) {   // 没选中的稍微暗一点
                paint.setColor(Color.argb(70, 0, 0, 20));
                c.drawRect(rect, paint);
            }
            c.restore();
            // 名字
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize((selected ? 30 : 26) * s);
            text.setColor(selected ? Color.WHITE : Color.argb(190, 255, 255, 255));
            c.drawText(g.name, X(cx), Y(y + CH + 40), text);
            c.restore();
        }
    }
}
