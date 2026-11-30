package com.jack.tvaquarium;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.KeyEvent;

/**
 * 调参面板（每个游戏里都有一份一样的，由 common/Tune.java.tmpl 生成，别手改）。
 *
 * 家长在电视上边玩边调速度、难度，不用改代码重装：
 * - 打开：遥控器「菜单」键（☰），或手机手柄上的「选择」键。
 * - ▲▼ 选参数，◀▶ 调大调小，OK 恢复默认，返回 / 菜单 / 选择 关闭。调好的值存在本机。
 *
 * 游戏里怎么用（三处）：
 *   1. 要调的值：float speed = Tune.f("speed", "移动速度", 1f, 0.5f, 2f, 0.1f);   // 键、名字、默认、最小、最大、步长
 *      整数用 Tune.i("enemies", "敌人数量", 4, 1, 8)。每帧调用也没关系（只是查一下数组）。
 *      建议在游戏开始时先把所有参数都调用一遍，这样面板一打开就能看到全部。
 *   2. dispatchKeyEvent 最前面：if (Tune.key(event)) return true;
 *   3. onDraw 最后：Tune.draw(canvas, getWidth(), getHeight());
 *   面板打开时 Tune.isOpen() 为 true，游戏可以据此暂停（比如 dt = 0）。
 * Tune.init(activity) 由 KidCare.init 自动调用。
 */
final class Tune {
    private static final int MAX = 16;
    private static final String[] keys = new String[MAX], labels = new String[MAX];
    private static final float[] val = new float[MAX], def = new float[MAX], lo = new float[MAX], hi = new float[MAX], step = new float[MAX];
    private static final boolean[] isInt = new boolean[MAX];
    private static int n, sel;
    private static boolean open;
    private static long openedAt;
    private static SharedPreferences prefs;
    private static final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF r = new RectF();

    private Tune() { }

    static void init(Activity a) {
        if (prefs == null) prefs = a.getSharedPreferences("tune", Context.MODE_PRIVATE);
        open = false;
    }

    static boolean isOpen() { return open; }

    static float f(String key, String label, float d, float min, float max, float st) {
        int i = find(key);
        if (i < 0) i = add(key, label, d, min, max, st, false);
        return i < 0 ? d : val[i];
    }

    static int i(String key, String label, int d, int min, int max) {
        int k = find(key);
        if (k < 0) k = add(key, label, d, min, max, 1, true);
        return k < 0 ? d : Math.round(val[k]);
    }

    private static int find(String key) {
        for (int k = 0; k < n; k++) if (keys[k].equals(key)) return k;
        return -1;
    }

    private static int add(String key, String label, float d, float min, float max, float st, boolean integer) {
        if (n >= MAX) return -1;
        keys[n] = key; labels[n] = label; def[n] = d; lo[n] = min; hi[n] = max; step[n] = st; isInt[n] = integer;
        val[n] = prefs != null ? prefs.getFloat(key, d) : d;
        if (val[n] < min || val[n] > max) val[n] = d;
        return n++;
    }

    /** 处理按键；返回 true 表示被面板吃掉了。 */
    static boolean key(KeyEvent e) {
        int c = e.getKeyCode();
        boolean toggle = c == KeyEvent.KEYCODE_MENU || c == KeyEvent.KEYCODE_BUTTON_SELECT;
        if (!open) {
            if (toggle) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && n > 0) { open = true; openedAt = System.currentTimeMillis(); sel = Math.min(sel, n - 1); }
                return n > 0;
            }
            return false;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: if (sel > 0) sel--; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (sel < n - 1) sel++; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: nudge(-1); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: nudge(1); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (e.getRepeatCount() == 0) { val[sel] = def[sel]; save(sel); }
                break;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_SELECT:
                if (e.getRepeatCount() == 0) open = false;
                break;
            default: break;
        }
        return true;
    }

    private static void nudge(int d) {
        float v = val[sel] + d * step[sel];
        if (v < lo[sel]) v = lo[sel];
        if (v > hi[sel]) v = hi[sel];
        val[sel] = Math.round(v / step[sel]) * step[sel];
        save(sel);
    }

    private static void save(int k) { if (prefs != null) prefs.edit().putFloat(keys[k], val[k]).apply(); }

    private static String fmt(int k) {
        if (isInt[k]) return String.valueOf(Math.round(val[k]));
        float v = val[k];
        return step[k] >= 1 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.US, step[k] >= 0.1f ? "%.1f" : "%.2f", v);
    }

    /** 画面板（屏幕像素坐标）。 */
    static void draw(Canvas c, int w, int h) {
        if (!open) return;
        float s = Math.min(w / 1600f, h / 900f), ox = (w - 1600 * s) / 2, oy = (h - 900 * s) / 2;
        float t = Math.min(1, (System.currentTimeMillis() - openedAt) / 220f), k = 1 - (1 - t) * (1 - t) * (1 - t);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb((int) (150 * k), 10, 12, 30));
        c.drawRect(0, 0, w, h, p);
        float pw = 900, rowH = 74, ph = 170 + n * rowH + 60;
        float l = 800 - pw / 2, top = 450 - ph / 2;
        c.save();
        c.scale(0.92f + 0.08f * k, 0.92f + 0.08f * k, ox + 800 * s, oy + 450 * s);
        p.setColor(Toon.OUTLINE);
        r.set(ox + (l - 5) * s, oy + (top - 5) * s, ox + (l + pw + 5) * s, oy + (top + ph + 5) * s);
        c.drawRoundRect(r, 40 * s, 40 * s, p);
        p.setColor(0xFFFFF8EC);
        r.set(ox + l * s, oy + top * s, ox + (l + pw) * s, oy + (top + ph) * s);
        c.drawRoundRect(r, 36 * s, 36 * s, p);
        p.setColor(0xFF7E8CE0);
        r.set(ox + l * s, oy + top * s, ox + (l + pw) * s, oy + (top + 26) * s);
        c.drawRoundRect(r, 36 * s, 36 * s, p);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(46 * s);
        p.setColor(0xFF3B2A2F);
        c.drawText("🔧 调一调", ox + 800 * s, oy + (top + 92) * s, p);
        p.setTypeface(Typeface.DEFAULT);
        for (int k2 = 0; k2 < n; k2++) {
            float y = top + 140 + k2 * rowH;
            boolean on = k2 == sel;
            if (on) {
                p.setColor(0x33FF9F43);
                r.set(ox + (l + 30) * s, oy + y * s, ox + (l + pw - 30) * s, oy + (y + rowH - 10) * s);
                c.drawRoundRect(r, 22 * s, 22 * s, p);
            }
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(34 * s);
            p.setColor(0xFF3B2A2F);
            c.drawText(labels[k2], ox + (l + 60) * s, oy + (y + 46) * s, p);
            // 滑条
            float bx = l + 420, bw = 300, cy = y + 32;
            float f = (val[k2] - lo[k2]) / Math.max(1e-6f, hi[k2] - lo[k2]);
            p.setColor(0xFFE6DCCB);
            r.set(ox + bx * s, oy + (cy - 7) * s, ox + (bx + bw) * s, oy + (cy + 7) * s);
            c.drawRoundRect(r, 7 * s, 7 * s, p);
            p.setColor(on ? 0xFFFF9F43 : 0xFFB9A88E);
            r.set(ox + bx * s, oy + (cy - 7) * s, ox + (bx + bw * f) * s, oy + (cy + 7) * s);
            c.drawRoundRect(r, 7 * s, 7 * s, p);
            float dx = bx + bw * (def[k2] - lo[k2]) / Math.max(1e-6f, hi[k2] - lo[k2]);
            p.setColor(0x883B2A2F);
            c.drawRect(ox + (dx - 1.5f) * s, oy + (cy - 14) * s, ox + (dx + 1.5f) * s, oy + (cy + 14) * s, p);
            p.setColor(Toon.OUTLINE);
            c.drawCircle(ox + (bx + bw * f) * s, oy + cy * s, 15 * s, p);
            p.setColor(on ? 0xFFFFC247 : Color.WHITE);
            c.drawCircle(ox + (bx + bw * f) * s, oy + cy * s, 11 * s, p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTextSize(32 * s);
            p.setColor(on ? 0xFFD8432B : 0xFF7A6258);
            c.drawText(fmt(k2), ox + (l + pw - 60) * s, oy + (y + 45) * s, p);
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(26 * s);
        p.setColor(0xFF7A6258);
        c.drawText("▲▼ 选择 · ◀▶ 调整 · OK 恢复默认 · 返回 关闭（竖线是默认值）", ox + 800 * s, oy + (top + ph - 30) * s, p);
        c.restore();
    }
}
