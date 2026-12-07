package com.jack.tvvehicle;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;

import java.util.Random;

/**
 * 启蒙小游戏的外壳：开始卡片（◀ ▶ 选章节）、暂停卡片、结算卡片、HUD、进度和星星（存本机）、音乐音效开关、帧循环。
 * 具体玩法由子类实现：begin / next / tick / drawScene / playKey。
 */
abstract class Shell extends View implements Choreographer.FrameCallback {
    static final float W = 1600, H = 900;
    static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;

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
    final String gameTitle;
    final int accent, titleCol;
    final String[] icons, names;
    final int levelCount, perRound;
    int curRound;   // 当前这一关的题数

    int state = TITLE, level, selLevel, unlocked, totalStars, qIndex, mistakes, earned, starsSounded, wrongRow;
    boolean qBusy;   // 当前这题已经答完（进度点用）
    final int[] lvStars = new int[16];
    float time, cardT, overT, lvShown, lvNudge, shownStars, starPulse;
    String say = "", lvLabel = "", starLabel = "0";
    int starLabelV = -1;
    float sayT = 9, sayDur = 2;
    float s = 1, ox, oy;

    Shell(Context context, String pref, String gameTitle, int accent, int titleCol,
          String[] icons, String[] names, String[] bIcons, String[] bNames, int perRound, int perRoundBaby) {
        super(context);
        this.gameTitle = gameTitle;
        this.accent = accent;
        this.titleCol = titleCol;
        this.icons = baby ? bIcons : icons;
        this.names = baby ? bNames : names;
        this.levelCount = this.icons.length;
        this.perRound = baby ? perRoundBaby : perRound;
        prefs = context.getSharedPreferences(pref, Context.MODE_PRIVATE);
        soundOn = prefs.getBoolean("sound", true);
        musicOn = prefs.getBoolean("music", true);
        unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
        for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
        countStars();
        selLevel = unlocked;
        lvShown = selLevel;
        shownStars = totalStars;
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setFontFeatureSettings("tnum");
        text.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
    }

    // ------------------------------------------------------------ 子类实现

    /** 开始一关（已经切到 PLAY、清零了计数）：出第一题。 */
    abstract void begin(int level);

    /** 这一关出几题（默认每关一样，小题库的关可以少几题）。 */
    int roundLen(int lv) { return perRound; }

    /** 上一题答完了，出下一题。 */
    abstract void next();

    /** 每帧推进（任何状态都会调用，自己判断 state == PLAY）。 */
    abstract void tick(float dt);

    /** 背景 + 场景 + 角色，全部画在这里（卡片和 HUD 由外壳盖在上面）。 */
    abstract void drawScene(Canvas c);

    /** PLAY 状态下的按键；repeat > 0 是按住连发。返回 true 表示处理了。 */
    abstract boolean playKey(int k, int repeat);

    void playKeyUp(int k) { }

    /** 离开游戏（切走、暂停）时释放按住的键。 */
    void releaseKeys() { }

    // ------------------------------------------------------------ 常用工具

    float X(float x) { return ox + x * s; }
    float Y(float y) { return oy + y * s; }

    static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
    static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
    static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
    static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
    static float approach(float cur, float target, float rate, float dt) {
        return cur + (target - cur) * (1 - (float) Math.exp(-rate * dt));
    }

    int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

    void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

    void note(int n) { if (soundOn && sfx != null) sfx.note(n); }

    void say(String str, float dur) { say = str; sayT = 0; sayDur = dur; }

    void sparks(float x, float y, int n, int color) { ui.fx.burst(x, y, color, n); }

    boolean playing() { return state == PLAY; }

    /** 这一题已经答错两次了：该给提示了。 */
    boolean hinting() { return wrongRow >= 2; }

    /** 记一次答错（只用来算星星，不惩罚）。 */
    void oops() { mistakes++; wrongRow++; }

    /** 当前题答完，进入下一题或结算。 */
    void qDone() {
        qIndex++;
        wrongRow = 0;
        qBusy = false;
        if (qIndex >= curRound) { finishRound(); return; }
        next();
    }

    private void countStars() {
        totalStars = 0;
        for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
    }

    // ------------------------------------------------------------ 流程

    void startLevel(int lv) {
        level = lv;
        curRound = roundLen(lv);
        lvLabel = "第 " + (lv + 1) + " 关";
        qIndex = 0; mistakes = 0; wrongRow = 0; qBusy = false;
        ui.fx.clear();
        state = PLAY;
        sound(Sfx.START);
        if (musicOn && music != null) music.restart();
        begin(lv);
    }

    private void finishRound() {
        earned = mistakes == 0 ? 3 : mistakes <= 3 ? 2 : 1;
        SharedPreferences.Editor ed = prefs.edit();
        if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
        if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
        ed.apply();
        countStars();
        selLevel = Math.min(unlocked, level + 1);
        state = OVER; cardT = 0; overT = 0; starsSounded = 0;
        if (music != null) music.pause();
        sound(Sfx.FANFARE);
    }

    void onLeave() {
        hidden = true;
        releaseKeys();
        if (state == PLAY) { state = PAUSE; cardT = 0; }
        if (music != null) music.pause();
    }

    void onReturn() { hidden = false; lastFrame = 0; kick(); }

    // ------------------------------------------------------------ 输入

    /** 返回 true 表示该退出游戏了。 */
    boolean back() {
        if (state == PLAY) {
            releaseKeys();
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

    boolean keyDown(int k, int repeat) {
        if (state == PLAY) return playKey(k, repeat);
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
            default:
        }
        return false;
    }

    boolean keyUp(int k) {
        if (state == PLAY) playKeyUp(k);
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
        }
        tick(dt);
        invalidate();
        kick();
    }

    // ------------------------------------------------------------ 绘制

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        s = Math.min(w / W, h / H);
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

    /** 说话泡泡：尖角指向 (tx, ty)，泡泡在尖角上方。 */
    void drawSay(Canvas c, float tx, float ty, float minLeft) {
        if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
        float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
        if (k <= 0.01f) return;
        text.setTextSize(38 * s);
        float tw = text.measureText(say) / s + 56;
        float bx = Math.max(minLeft + tw / 2, Math.min(W - 20 - tw / 2, tx + 30)), by = ty - 40;
        c.save();
        c.scale(k, k, X(tx), Y(ty));
        path.reset(); path.moveTo(X(tx - 12), Y(by + 30)); path.lineTo(X(tx + 26), Y(by + 30)); path.lineTo(X(tx), Y(ty)); path.close();
        ui.stroke.setStrokeWidth(7 * s);
        ui.stroke.setColor(Toon.OUTLINE);
        c.drawPath(path, ui.stroke);
        ui.panel(c, bx - tw / 2, by - 36, bx + tw / 2, by + 36, 36, Color.WHITE);
        paint.setColor(Color.WHITE);
        c.drawPath(path, paint);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(0xFF6D4C41);
        c.drawText(say, X(bx) + ui.inkDx(text, say), Y(by + 14), text);   // 按墨迹居中
        c.restore();
    }

    /** 一行说明：弹出、停一会儿、淡出（不带尖角，放在不挡画面的地方）。 */
    void drawCaption(Canvas c, float cx, float cy) {
        if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
        float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
        if (k <= 0.01f) return;
        text.setTextSize(40 * s);
        float tw = text.measureText(say) / s + 60;
        c.save();
        c.scale(k, k, X(cx), Y(cy));
        ui.panel(c, cx - tw / 2, cy - 34, cx + tw / 2, cy + 34, 34, Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(0xFF6D4C41);
        c.drawText(say, X(cx) + ui.inkDx(text, say), Y(cy + 14), text);
        c.restore();
    }

    private void drawHud(Canvas c) {
        float cy = 54, left = 40;
        if (state != TITLE) {
            ui.pill(c, left, 22, 240, "🎯", lvLabel, accent, 0);
            float dx = 36, start = 800 - (curRound - 1) * dx / 2;
            for (int i = 0; i < curRound; i++) {
                boolean done = i < qIndex || (i == qIndex && qBusy);
                boolean curr = i == qIndex && state == PLAY && !qBusy;
                float r = curr ? 12 + 2 * (float) Math.sin(time * 6) : 9;
                if (done || curr) {
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                }
                paint.setColor(done ? 0xFFFF9800 : curr ? 0xFFFFF176 : Color.argb(80, 121, 85, 72));
                c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
            }
        }
        int sv = Math.round(shownStars);
        if (sv != starLabelV) { starLabelV = sv; starLabel = String.valueOf(sv); }
        ui.pill(c, W - 40 - 190, 22, 190, "⭐", starLabel, 0xFFFFB300, starPulse);
        if (baby) ui.pill(c, state != TITLE ? 1060 : left, 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
    }

    private void drawStar(Canvas c, float cx, float cy, float r, int color) {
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

    private void drawLevelPicker(Canvas c, float cy, float scale) {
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
            int base = locked ? Color.rgb(161, 136, 127) : accent;
            paint.setColor((Toon.dark(base, 0.8f) & 0x00FFFFFF) | (a << 24));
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
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.argb(a, 255, 255, 255));
            if (locked) {
                text.setTextSize(70 * s);
                c.drawText("🔒", X(x), Y(cy + 20), text);
            } else {
                String ic = icons[i];
                text.setTextSize((ic.length() > 5 ? 44 : 56) * s);
                c.drawText(ic, X(x), Y(cy - 24), text);
                text.setTextSize(28 * s);
                c.drawText(names[i], X(x), Y(cy + 30), text);
                for (int st = 0; st < 3; st++)
                    drawStar(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
            }
            c.restore();
        }
        c.restore();
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(56 * scale * s);
        text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
        c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
        text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
        c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
    }

    private void drawCard(Canvas c) {
        final int ink = Ui.INK, soft = 0xFF6D5A63;
        String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
        text.setTextAlign(Paint.Align.CENTER);
        if (state == TITLE) {
            ui.beginCard(c, cardT * 0.4f, 1000, 640, accent);
            ui.title(c, gameTitle, 800, 232, 74, titleCol);   // 215 时字顶压到顶部彩条
            drawLevelPicker(c, 390, 1);
            ui.center(c, "⭐ " + totalStars, 800, 565, 38, ink);
            ui.button(c, 800, 646, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
            ui.hints(c, 734, mus, snd);   // 按钮呼吸放大后的阴影底≈697，胶囊顶 708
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
            ui.beginCard(c, cardT * 0.4f, 1000, 640, accent);
            String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
            float tk = Math.max(0.01f, easeOutBack(overT / 0.4f));
            c.save(); c.scale(tk, tk, X(800), Y(200));
            ui.title(c, title, 800, 236, 72, titleCol);
            c.restore();
            ui.stars(c, 800, 330, earned, 3, overT - 0.2f);
            drawLevelPicker(c, 560, 0.62f);
            ui.hints(c, 720, mus, snd, "OK ▶ 开始");
            ui.endCard(c);
        }
    }
}
