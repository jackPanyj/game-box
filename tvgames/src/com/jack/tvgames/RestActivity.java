package com.jack.tvgames;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * 休息页：游戏玩到家长设定的时间后，由游戏里的 KidCare 打开。
 * 倒数 60 秒，看看远处、眨眨眼；倒数完之前按什么键都关不掉，倒数完按 OK 回到游戏。
 */
public class RestActivity extends Activity {
    private static final long REST_MS = 60000;
    private RestView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Emo.init(this, !getSharedPreferences("hub", Context.MODE_PRIVATE).getBoolean("classic", false));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new RestView(this);
        setContentView(view);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_HOME) return super.onKeyDown(keyCode, event);
        if (view.done() && event.getRepeatCount() == 0 && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A || keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B)) {
            // 休息完：从现在开始重新计时
            SharedPreferences p = getSharedPreferences("hub", Context.MODE_PRIVATE);
            long now = SystemClock.elapsedRealtime();
            p.edit().putLong("sess", now).putLong("last", now).apply();
            finish();
            return true;
        }
        if (!view.done()) view.nudge();
        return true;   // 倒数没完：吃掉所有按键
    }

    @Override
    protected void onUserLeaveHint() {
        // 按 Home 离开也算休息开始；再回来继续倒数
        super.onUserLeaveHint();
    }

    static class RestView extends View implements Choreographer.FrameCallback {
        private final long startAt = SystemClock.uptimeMillis();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Shader bg;
        private int bgH = -1;
        private float nudgeT = 9;
        private boolean chimed;
        private long lastFrame;

        RestView(Context c) {
            super(c);
            text.setTypeface(HubActivity.font(c));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
        }

        boolean done() { return SystemClock.uptimeMillis() - startAt >= REST_MS; }

        void nudge() { nudgeT = 0; }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Choreographer.getInstance().postFrameCallback(this); }

        @Override protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            if (sfx != null) { sfx.release(); sfx = null; }
            super.onDetachedFromWindow();
        }

        @Override public void doFrame(long nanos) {
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            nudgeT += dt;
            if (done() && !chimed) { chimed = true; if (sfx != null) sfx.play(Sfx.OPEN); }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(129, 212, 250), Color.rgb(200, 230, 201)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            float el = (SystemClock.uptimeMillis() - startAt) / 1000f;
            float in = easeOutBack(Math.min(1, el / 0.5f));
            boolean fin = done();
            float cx = w / 2f, u = h / 900f;
            // 远处的小山和太阳：提示“看看远处”
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawCircle(w * 0.2f, h * 1.25f, h * 0.55f, paint);
            c.drawCircle(w * 0.85f, h * 1.3f, h * 0.6f, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawCircle(w * 0.84f, h * 0.18f, 60 * u, paint);

            c.save();
            c.scale(in, in, cx, h * 0.45f);
            float shake = nudgeT < 0.35f ? (float) Math.sin(nudgeT * 50) * 12 * u * (1 - nudgeT / 0.35f) : 0;
            text.setTextSize(150 * u);
            float bob = (float) Math.sin(el * 2.2f) * 10 * u;
            boolean blink = (el % 3.2f) > 3.0f;   // 偶尔眨一下眼
            Emo.text(c, blink ? "😌" : "👀", cx + shake, h * 0.3f + bob, text);
            text.setColor(Color.rgb(40, 53, 147));
            text.setTextSize(84 * u);
            Emo.text(c, fin ? "休息好啦！" : "休息一下吧", cx + shake, h * 0.45f, text);
            text.setTextSize(40 * u);
            text.setColor(Color.argb(220, 40, 53, 147));
            Emo.text(c, fin ? "可以接着玩啦" : "看看窗外远处的东西，眨眨眼睛", cx, h * 0.53f, text);

            // 倒数圆环
            float left = Math.max(0, REST_MS / 1000f - el);
            float r = 70 * u, ry = h * 0.72f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(14 * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.argb(70, 40, 53, 147));
            c.drawCircle(cx, ry, r, paint);
            paint.setColor(fin ? Color.rgb(102, 187, 106) : Color.rgb(255, 167, 38));
            rect.set(cx - r, ry - r, cx + r, ry + r);
            c.drawArc(rect, -90, 360 * (1 - left / (REST_MS / 1000f)), false, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(52 * u);
            text.setColor(Color.rgb(40, 53, 147));
            Emo.text(c, fin ? "✓" : String.valueOf((int) Math.ceil(left)), cx, ry + 18 * u, text);
            c.restore();

            if (fin) {   // 倒数完：提示按 OK，弹出来
                float k = easeOutBack(Math.min(1, (el - REST_MS / 1000f) / 0.4f));
                c.save();
                c.scale(k, k, cx, h * 0.9f);
                paint.setColor(Color.rgb(92, 107, 192));
                rect.set(cx - 220 * u, h * 0.9f - 44 * u, cx + 220 * u, h * 0.9f + 44 * u);
                c.drawRoundRect(rect, 44 * u, 44 * u, paint);
                text.setTextSize(40 * u);
                text.setColor(Color.WHITE);
                Emo.text(c, "按 OK 继续玩", cx, h * 0.9f + 14 * u, text);
                c.restore();
            } else {
                text.setTextSize(28 * u);
                text.setColor(Color.argb((int) (150 * easeOutCubic(Math.min(1, el))), 40, 53, 147));
                Emo.text(c, "时间到了会提醒你哦", cx, h * 0.9f, text);
            }
        }
    }
}
