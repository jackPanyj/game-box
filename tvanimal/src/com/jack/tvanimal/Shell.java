package com.jack.tvanimal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;

import java.util.Random;

/**
 * 学习小游戏的公共外壳：帧循环、遥控器输入、开始 / 暂停 / 结算卡片、选章节、星星进度、HUD。
 * 具体玩法由子类 Game 实现（startRound / updateRound / drawScene / roundKey）。
 */
abstract class Shell extends View implements Choreographer.FrameCallback {
    static final float W = 1600, H = 900;
    static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
    static final int K_L = 0, K_R = 1, K_U = 2, K_D = 3;

    final Ui ui = new Ui();
    final Random random = new Random();
    final SharedPreferences prefs;
    final boolean baby = KidCare.baby();
    final String suffix = baby ? "_baby" : "";
    final int levelCount;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect = new RectF();
    Sfx sfx = new Sfx();
    Music music = new Music();
    boolean soundOn, musicOn, hidden, frameScheduled;
    long lastFrame;

    int state = TITLE, level, selLevel, unlocked, totalStars, earned, starsSounded;
    final int[] lvStars = new int[12];
    float s = 1, ox, oy, time, cardT, overT, lvShown, lvNudge, starPulse, shownStars;
    final boolean[] held = new boolean[4];
    final boolean[] axisOn = new boolean[4];

    Shell(Context context, String pref, int levelCount) {
        super(context);
        this.levelCount = levelCount;
        prefs = context.getSharedPreferences(pref, Context.MODE_PRIVATE);
        soundOn = prefs.getBoolean("sound", true);
        musicOn = prefs.getBoolean("music", true);
        unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
        for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
        countStars();
        selLevel = unlocked;
        lvShown = selLevel;
        shownStars = totalStars;
        setFocusable(true);
    }

    // ------------------------------------------------------------ 子类要实现的

    abstract String gameTitle();
    abstract String levelName(int i);
    abstract void levelIcon(Canvas c, int i, float x, float y, float size, int alpha);
    abstract void startRound(int lv);
    abstract void updateRound(float dt);
    /** 每帧都调（任何状态），做背景里的小动画。 */
    void updateIdle(float dt) { }
    abstract void drawScene(Canvas c);
    /** 游戏中按键（单次，不含连发）；方向键的“按住”状态用 held[] 读。 */
    abstract boolean roundKey(int k);
    abstract int roundTotal();
    abstract int roundDone();
    int accent() { return 0xFFFFA726; }
    int titleColor() { return 0xFFFF7043; }

    // ------------------------------------------------------------ 流程

    void countStars() {
        totalStars = 0;
        for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
    }

    int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

    void begin(int lv) {
        level = lv;
        ui.fx.clear();
        state = PLAY;
        sound(Sfx.START);
        if (musicOn && music != null) music.restart();
        startRound(lv);
    }

    /** 一关做完：stars 1～3。 */
    void finishRound(int stars) {
        earned = Math.max(1, Math.min(3, stars));
        if (earned > lvStars[level]) {
            lvStars[level] = earned;
            prefs.edit().putInt("stars" + suffix + "_" + level, earned).apply();
            countStars();
        }
        if (level + 1 < levelCount && level + 1 > unlocked) {
            unlocked = level + 1;
            prefs.edit().putInt("unlock" + suffix, unlocked).apply();
        }
        selLevel = Math.min(unlocked, level + 1);
        state = OVER; cardT = 0; overT = 0; starsSounded = 0;
        sound(Sfx.FANFARE);
        for (int i = 0; i < 24; i++) ui.fx.burst(300 + random.nextInt(1000), 200 + random.nextInt(200), 0, 1, Ui.Fx.CONFETTI);
    }

    void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

    void onLeave() {
        hidden = true;
        if (state == PLAY) { state = PAUSE; cardT = 0; }
        if (music != null) music.pause();
    }

    void onReturn() { hidden = false; lastFrame = 0; kick(); }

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

    private static int dirOf(int k) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return K_L;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return K_R;
            case KeyEvent.KEYCODE_DPAD_UP: return K_U;
            case KeyEvent.KEYCODE_DPAD_DOWN: return K_D;
            default: return -1;
        }
    }

    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN};

    /** 手柄摇杆 / 十字键：转成方向键按下 / 松开。 */
    void axis(float x, float y) {
        boolean[] n = {x < -0.5f, x > 0.5f, y < -0.5f, y > 0.5f};
        for (int i = 0; i < 4; i++) {
            if (n[i] && !axisOn[i]) keyDown(PAD_KEYS[i], 0);
            if (!n[i] && axisOn[i]) held[i] = false;
            axisOn[i] = n[i];
        }
    }

    float dirX() { return (held[K_R] ? 1 : 0) - (held[K_L] ? 1 : 0); }
    float dirY() { return (held[K_D] ? 1 : 0) - (held[K_U] ? 1 : 0); }

    boolean keyUp(int k) {
        int d = dirOf(k);
        if (d >= 0) held[d] = false;
        return false;
    }

    boolean keyDown(int k, int repeat) {
        int d = dirOf(k);
        if (d >= 0) held[d] = true;
        if (repeat > 0) return true;
        if (state == PLAY) return roundKey(k) || d >= 0;
        if (isOk(k)) {
            if (state == TITLE || (state == OVER && overT > 0.6f)) begin(selLevel);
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
                int dd = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                if (state == PAUSE) { if (dd < 0) begin(level); return true; }
                int nl = Math.max(0, Math.min(unlocked, selLevel + dd));
                if (nl != selLevel) { selLevel = nl; sound(Sfx.MOVE); }
                else lvNudge = dd;
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ 帧循环

    void kick() {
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
        step(dt);
        invalidate();
        kick();
    }

    void step(float dt) {
        time += dt;
        ui.fx.update(dt);
        cardT = Math.min(1, cardT + dt / 0.4f);
        overT += dt;
        starPulse = Math.max(0, starPulse - dt * 3);
        lvNudge = Ui.approach(lvNudge, 0, 10, dt);
        lvShown = Ui.approach(lvShown, selLevel, 12, dt);
        float sOld = shownStars;
        shownStars = Ui.approach(shownStars, totalStars, 6, dt);
        if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
        if ((int) sOld != (int) shownStars) starPulse = 1;
        updateIdle(dt);
        if (state == OVER) {
            while (starsSounded < earned && overT > 0.55f + starsSounded * 0.18f) { starsSounded++; sound(Sfx.STAR); }
        }
        if (state == PLAY) updateRound(dt);
    }

    // ------------------------------------------------------------ 绘制

    float X(float x) { return ox + x * s; }
    float Y(float y) { return oy + y * s; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        s = Math.max(w / W, h / H);
        ox = (w - W * s) / 2; oy = (h - H * s) / 2;
        ui.frame(s, ox, oy, w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        drawScene(c);
        ui.fx.draw(c);
        drawHud(c);
        if (state != PLAY && cardT > 0) drawCard(c);
    }

    /** 题目提示条：圆角面板 + 大字。 */
    void prompt(Canvas c, String str, float cx, float y, float size, int color) {
        ui.text.setTextSize(size * s);
        float w = ui.text.measureText(str) / s + 90;
        ui.panel(c, cx - w / 2, y - size * 0.85f, cx + w / 2, y + size * 0.45f, 40, Color.WHITE);
        ui.center(c, str, cx, y, size, color);
    }

    void drawHud(Canvas c) {
        float left = 40;
        if (state != TITLE) {
            ui.pill(c, left, 22, 300, null, levelName(level), 0xFFFF9F43, 0);
            int total = roundTotal();
            if (total > 0) {
                float dx = Math.min(40, 600f / total), start = 800 - (total - 1) * dx / 2, cy = 54;
                int done = roundDone();
                for (int i = 0; i < total; i++) {
                    boolean d = i < done, cur = i == done && state == PLAY;
                    float r = cur ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    if (d || cur) {
                        paint.setColor(Toon.OUTLINE);
                        c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                    }
                    paint.setColor(d ? Color.rgb(255, 152, 0) : cur ? Color.rgb(255, 241, 118) : Color.argb(80, 121, 85, 72));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
        }
        ui.pill(c, W - 40 - 190, 22, 190, "⭐", String.valueOf(Math.round(shownStars)), 0xFFFFB300, starPulse);
        if (baby) ui.pill(c, left, state != TITLE ? 98 : 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
    }

    // ---------- 卡片

    void drawLevelPicker(Canvas c, float cy, float scale) {
        float spacing = 270 * scale;
        c.save();
        rect.set(X(330), Y(cy - 140 * scale), X(1270), Y(cy + 140 * scale));
        c.clipRect(rect);
        for (int i = 0; i <= Math.min(levelCount - 1, unlocked + 1); i++) {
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
            int base = locked ? Color.rgb(161, 136, 127) : accent();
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
            if (locked) {
                ui.label(c, "🔒", x, cy + 20, 70, Color.argb(a, 255, 255, 255), 0, Paint.Align.CENTER);
            } else {
                levelIcon(c, i, x, cy - 40, 84, a);
                ui.label(c, levelName(i), x, cy + 30, 30, Color.argb(a, 255, 255, 255), 0, Paint.Align.CENTER);
                if (a < 255) { rect.set(X(x - 70), Y(cy + 38), X(x + 70), Y(cy + 82)); c.saveLayerAlpha(rect, a); }   // 星星跟着卡片一起变淡
                for (int st = 0; st < 3; st++)
                    ui.star(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i], 0);
                if (a < 255) c.restore();
            }
            c.restore();
        }
        c.restore();
        // 一排小圆点：一共几关、现在选的是第几关（关多了也看得到全部）
        if (levelCount > 1) {
            float gap = 26 * scale, dy = cy + 126 * scale, x0 = 800 - (levelCount - 1) * gap / 2;
            for (int i = 0; i < levelCount; i++) {
                float near = Math.max(0, 1 - Math.abs(i - lvShown));
                float r = (6 + 4 * near) * scale;
                boolean locked = i > unlocked;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x0 + i * gap), Y(dy), (r + 2.5f) * s, paint);
                paint.setColor(locked ? Color.rgb(190, 175, 170) : near > 0.5f ? Color.rgb(255, 202, 40) : accent());
                c.drawCircle(X(x0 + i * gap), Y(dy), r * s, paint);
            }
        }
        ui.label(c, "◀", 360 - (lvNudge < 0 ? -lvNudge * 10 : 0), cy + 20, 56 * scale,
                selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47), 0, Paint.Align.CENTER);
        ui.label(c, "▶", 1240 + (lvNudge > 0 ? lvNudge * 10 : 0), cy + 20, 56 * scale,
                selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47), 0, Paint.Align.CENTER);
    }

    void drawCard(Canvas c) {
        final int accent = accent(), titleCol = titleColor(), ink = Ui.INK, soft = 0xFF6D5A63;
        String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
        if (state == TITLE) {
            ui.beginCard(c, cardT * 0.4f, 1000, 640, accent);
            ui.title(c, gameTitle(), 800, 238, 76, titleCol);
            drawLevelPicker(c, 400, 1);
            ui.center(c, "⭐ " + totalStars, 800, 584, 40, ink);
            ui.button(c, 800, 646, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
            ui.hints(c, 736, mus, snd);   // 按钮呼吸放大后的阴影底≈697，胶囊顶 710
            ui.endCard(c);
        } else if (state == PAUSE) {
            ui.beginCard(c, cardT * 0.4f, 1000, 560, accent);
            ui.title(c, "休息一下", 800, 285, 74, titleCol);
            ui.button(c, 800, 395, 320, 90, "OK 继续", 0xFF4CAF50, 1);
            ui.center(c, "◀ 重新来", 800, 505, 38, ink);
            ui.center(c, "返回 退出", 800, 565, 38, soft);
            ui.hints(c, 650, mus, snd);
            ui.endCard(c);
        } else {
            ui.beginCard(c, cardT * 0.4f, 1000, 640, accent);
            String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
            float tk = Math.max(0.01f, Ui.outBack(overT / 0.4f));
            c.save(); c.scale(tk, tk, X(800), Y(240));
            ui.title(c, title, 800, 252, 72, titleCol);
            c.restore();
            ui.stars(c, 800, 345, earned, 3, overT - 0.2f);
            drawLevelPicker(c, 545, 0.8f);
            ui.hints(c, 730, mus, snd, "OK 开始");
            ui.endCard(c);
        }
    }
}
