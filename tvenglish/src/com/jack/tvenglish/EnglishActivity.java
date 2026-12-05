package com.jack.tvenglish;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 英语课本：空壳。画一个主题背景，加开始 / 暂停卡片（带缓动）；▲ 开关音乐，▼ 开关音效。
 * 返回 / B / Start 打开暂停卡片，卡片上再按一次返回就退出。课文内容和读音在后续任务里加。
 */
public class EnglishActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KidCare.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        game = new GameView(this, getIntent().getBooleanExtra("gallery", false), getIntent().getIntExtra("page", 0));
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (event.getRepeatCount() == 0 && game.keyDown(keyCode)) return true;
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir]); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2;

        private final SharedPreferences prefs;
        private final Ui ui = new Ui();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private Speech speech;   // 读音，课文界面接入时创建
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;
        private int state = TITLE;
        private float cardT, time, s = 1;

        // 画廊调试模式（intent 带 gallery=true，可选 page=N 从第 N 页开始，0 起）：网格显示全部 pic 图和 key，◀▶ 翻页
        private static final int G_COLS = 6, G_ROWS = 3, G_PER = G_COLS * G_ROWS;
        private final boolean gallery;
        private final List<Item> galleryItems = new ArrayList<Item>();
        private int page;
        private float pageT = 1, pageDir;

        GameView(Context context, boolean gallery, int startPage) {
            super(context);
            this.gallery = gallery;
            if (gallery) {
                state = PLAY;
                try {
                    InputStream in = context.getAssets().open("tvenglish/content.txt");
                    Lessons L = Lessons.parse(in);
                    in.close();
                    for (Unit u : L.units) for (Item i : u.items) if (i.pic) galleryItems.add(i);
                    page = Math.max(0, Math.min(startPage, (galleryItems.size() - 1) / G_PER));
                } catch (Exception e) {
                    android.util.Log.e("EnglishActivity", "gallery: cannot load content", e);
                }
            }
            prefs = context.getSharedPreferences("english", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
        }

        void onLeave() {
            hidden = true;
            if (speech != null) speech.stop();
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        /** 返回 true 表示该退出了。 */
        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            return true;
        }

        boolean keyDown(int keyCode) {
            if (gallery && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                int pages = Math.max(1, (galleryItems.size() + G_PER - 1) / G_PER);
                int d = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                page = (page + d + pages) % pages;
                pageT = 0; pageDir = d;
                return true;
            }
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK);
                    if (music != null) { if (!musicOn) music.pause(); else if (state == PLAY) music.resume(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                    if (state == TITLE) {
                        state = PLAY; sound(Sfx.START);
                        if (musicOn && music != null) music.restart();
                    } else if (state == PAUSE) {
                        state = PLAY; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                    }
                    return true;
                default:
                    return false;
            }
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
            if (speech != null) { speech.release(); speech = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            time += dt;
            cardT = Math.min(5, cardT + dt);
            pageT = Math.min(1, pageT + dt / 0.35f);
            ui.fx.update(dt);
            invalidate();
            kick();
        }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.max(w / W, h / H);
            ui.frame(s, (w - W * s) / 2, (h - H * s) / 2, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            ui.sky(c, Color.rgb(179, 229, 252), Color.rgb(255, 249, 196));
            ui.cloud(c, 300 + 40 * (float) Math.sin(time * 0.4f), 170, 260, 230);
            ui.cloud(c, 1200 - 50 * (float) Math.sin(time * 0.3f), 260, 320, 200);
            ui.fx.draw(c);
            if (gallery) drawGallery(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        private void drawGallery(Canvas c) {
            int pages = Math.max(1, (galleryItems.size() + G_PER - 1) / G_PER);
            ui.center(c, "画廊 " + (page + 1) + "/" + pages + "   ◀▶ 翻页", W / 2, 52, 36, Color.rgb(57, 73, 171));
            float e = Ui.outCubic(pageT);
            float dx = (1 - e) * 120 * pageDir;
            for (int n = 0; n < G_PER; n++) {
                int idx = page * G_PER + n;
                if (idx >= galleryItems.size()) break;
                Item it = galleryItems.get(idx);
                float cx = 50 + 125 + (n % G_COLS) * 250 + dx, cy = 200 + (n / G_COLS) * 268;
                ui.panel(c, cx - 115, cy - 112, cx + 115, cy + 140, 22, Color.argb(200, 255, 255, 255));
                Pics.draw(c, it.id, ui.X(cx), ui.Y(cy), 200 * s);
                ui.center(c, it.id, cx, cy + 130, 26, Pics.has(it.id) ? Color.rgb(66, 66, 66) : Color.rgb(229, 57, 53));
            }
        }

        private void drawCard(Canvas c) {
            ui.beginCard(c, cardT, 1000, 520, Color.rgb(92, 107, 192));
            ui.title(c, state == TITLE ? "英语课本" : "休息一下", W / 2, 330, 110, Color.rgb(57, 73, 171));
            ui.center(c, state == TITLE ? "按 OK 开始" : "按 OK 继续，再按返回退出", W / 2, 470, 48, Color.rgb(96, 96, 96));
            ui.hints(c, 640, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
