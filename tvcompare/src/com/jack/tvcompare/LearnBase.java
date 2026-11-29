package com.jack.tvcompare;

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
import java.util.TimeZone;

/**
 * 学习类游戏的公共外壳：开始卡片（◀ ▶ 选章节）、暂停卡片、结算卡片、HUD、进度和星星存档、
 * 贴纸、帧循环和遥控器输入。具体玩法由子类实现（newRound / newQuestion / updateGame / drawGame / gameKey）。
 */
abstract class LearnBase extends View implements Choreographer.FrameCallback {
    static final float W = 1600, H = 900;
    static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
    static final String[] STICKERS = {"🐻", "🐱", "🐼", "🐨", "🐯", "🐰", "🐶", "🐸", "🐵", "🐧", "🐤", "🐙",
            "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};
    static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "太聪明了！", "就是它！"};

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

    // 子类用 setup() 填
    String gameTitle = "";
    String[] icons, names, bIcons, bNames;
    int accent = 0xFFFFA726, titleCol = 0xFFFF7043, levelCol = 0xFFFF9800;
    int skyTop = Color.rgb(255, 243, 224), skyBottom = Color.rgb(255, 224, 178);
    boolean freeChoice;
    int levelCount, perRound;
    int hudIconLevel = 0;
    String hudLevelIcon = "⭐";
    String hudLevelWord = "第 ";

    int state = TITLE, level, selLevel, unlocked, stickers, streak, totalStars;
    final int[] lvStars = new int[16];
    long lastDay;
    int qIndex, mistakes, earned, starsSounded;
    String earnedSticker;
    boolean newDay;
    /** 当前这题已经答错的次数（过关或换题时清零）。 */
    int wrongNow;
    boolean qActive;   // 当前题正在等孩子作答（HUD 上的当前点会呼吸）

    float time, cardT, overT, lvShown, lvNudge, starPulse, shownStars;
    float s = 1, ox, oy;
    String say = "";
    float sayT = 9, sayDur = 2;

    LearnBase(Context context, String prefName) {
        super(context);
        prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setFontFeatureSettings("tnum");
        text.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
    }

    /** 子类构造函数里调用：给出标题、章节图标和名字（宝宝模式用另一组）。 */
    final void setup(String title, String[] icons, String[] names, String[] bIcons, String[] bNames, boolean free, int perRound, int babyPerRound) {
        gameTitle = title;
        this.icons = icons; this.names = names; this.bIcons = bIcons; this.bNames = bNames;
        freeChoice = free;
        levelCount = baby ? bIcons.length : icons.length;
        this.perRound = baby ? babyPerRound : perRound;
        soundOn = prefs.getBoolean("sound", true);
        musicOn = prefs.getBoolean("music", true);
        unlocked = free ? levelCount - 1 : Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
        for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
        stickers = prefs.getInt("stickers", 0);
        streak = prefs.getInt("streak", 0);
        lastDay = prefs.getLong("lastDay", 0);
        if (today() - lastDay > 1) streak = 0;
        countStars();
        selLevel = free ? Math.min(prefs.getInt("last" + suffix, 0), levelCount - 1) : unlocked;
        lvShown = selLevel;
        shownStars = totalStars;
    }

    static long today() {
        long now = System.currentTimeMillis();
        return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
    }

    void countStars() {
        totalStars = 0;
        for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
    }

    // ------------------------------------------------------------ 子类实现

    abstract void newRound();
    abstract void newQuestion();
    abstract void updateGame(float dt);
    abstract void drawBackground(Canvas c);
    abstract void drawGame(Canvas c);
    /** PLAY 状态下的按键（单次，已过滤连发）；返回 true 表示处理了。 */
    abstract boolean gameKey(int k);

    // ------------------------------------------------------------ 流程

    int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

    void startLevel(int lv) {
        level = lv;
        qIndex = 0; mistakes = 0; wrongNow = 0;
        ui.fx.clear();
        state = PLAY;
        if (freeChoice) prefs.edit().putInt("last" + suffix, lv).apply();
        sound(Sfx.START);
        if (musicOn && music != null) music.restart();
        newRound();
        newQuestion();
    }

    /** 本题答完了：换下一题，或者结算。 */
    void nextQuestion() {
        qIndex++;
        wrongNow = 0;
        if (qIndex >= perRound) { finishRound(); return; }
        newQuestion();
    }

    /** 答对：音效 + 星星 + 夸一句。 */
    void cheer(float x, float y, int color) {
        sound(Sfx.RIGHT);
        say(PRAISE[random.nextInt(PRAISE.length)], 1.4f);
        ui.fx.burst(x, y, color, 18);
        ui.fx.burst(x, y, 0xFFFFCA28, 8, Ui.Fx.DOT);
    }

    /** 答错：软软的一声，只记一次，不扣分。 */
    void oops() {
        sound(Sfx.OOPS);
        mistakes++;
        wrongNow++;
    }

    void finishRound() {
        earned = mistakes == 0 ? 3 : mistakes <= 2 ? 2 : 1;
        SharedPreferences.Editor ed = prefs.edit();
        if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
        if (!freeChoice && level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
        earnedSticker = STICKERS[stickers % STICKERS.length];
        stickers++;
        ed.putInt("stickers", stickers);
        long d = today();
        newDay = d != lastDay;
        if (newDay) {
            streak = d - lastDay == 1 ? streak + 1 : 1;
            lastDay = d;
            ed.putInt("streak", streak).putLong("lastDay", lastDay);
        }
        ed.apply();
        countStars();
        selLevel = Math.min(unlocked, freeChoice ? level : level + 1);
        state = OVER; cardT = 0; overT = 0; starsSounded = 0; qActive = false;
        if (music != null) music.pause();
        sound(Sfx.FANFARE);
    }

    void onLeave() {
        hidden = true;
        if (state == PLAY) { state = PAUSE; cardT = 0; }
        if (music != null) music.pause();
    }

    void onReturn() { hidden = false; lastFrame = 0; kick(); }

    void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

    void say(String str, float dur) { say = str; sayT = 0; sayDur = dur; }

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

    boolean keyDown(int k, int repeat) {
        if (repeat > 0) return true;   // 全是单次操作，按住连发的忽略
        if (state == PLAY) return gameKey(k);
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
        baseUpdate(dt);
        invalidate();
        kick();
    }

    private void baseUpdate(float dt) {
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
            float st = 0.6f + earned * 0.28f + 0.2f;
            if (earned > 0 && overT > st && overT - dt <= st) sound(Sfx.STICKER);
        }
        if (state == PLAY) updateGame(dt);
    }

    // ------------------------------------------------------------ 缓动

    static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
    static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
    static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
    static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
    static float approach(float cur, float target, float rate, float dt) {
        return cur + (target - cur) * Math.min(1, dt * rate);   // 指数缓动：先快后慢地追上目标
    }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ------------------------------------------------------------ 画面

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
        drawBackground(c);
        if (state == PLAY) drawGame(c);
        ui.fx.draw(c);
        drawHud(c);
        if (state != PLAY && cardT > 0) drawCard(c);
    }

    /** 小动物说话的气泡：(x, y) 是气泡尖角指向的位置（说话人的头顶）。 */
    void drawBubble(Canvas c, float x, float y) {
        if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
        float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
        if (k <= 0.01f) return;
        text.setTextSize(36 * s);
        text.setTextAlign(Paint.Align.CENTER);
        float tw = text.measureText(say) / s + 50;
        float bx = Math.max(20 + tw / 2, Math.min(W - 20 - tw / 2, x)), by = y - 60;
        c.save();
        c.scale(k, k, X(x), Y(y));
        path.reset(); path.moveTo(X(x - 14), Y(by + 30)); path.lineTo(X(x + 14), Y(by + 30)); path.lineTo(X(x), Y(y)); path.close();
        ui.stroke.setStrokeWidth(7 * s);
        ui.stroke.setColor(Toon.OUTLINE);
        c.drawPath(path, ui.stroke);
        ui.panel(c, bx - tw / 2, by - 34, bx + tw / 2, by + 34, 34, Color.WHITE);
        paint.setColor(Color.WHITE);
        c.drawPath(path, paint);
        text.setColor(Color.rgb(121, 85, 72));
        c.drawText(say, X(bx), Y(by + 13), text);
        c.restore();
    }

    void drawHud(Canvas c) {
        float cy = 54, left = 40;
        if (state != TITLE) {
            ui.pill(c, left, 22, 240, hudLevelIcon, hudLevelWord + (level + 1) + " 关", levelCol, 0);
            float dx = Math.min(40, 560f / perRound), start = 800 - (perRound - 1) * dx / 2;
            for (int i = 0; i < perRound; i++) {
                boolean done = i < qIndex;
                boolean curr = i == qIndex && state == PLAY;
                float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                if (done || curr) {
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                }
                paint.setColor(done ? Color.rgb(255, 152, 0) : curr ? Color.rgb(255, 241, 118) : Color.argb(80, 121, 85, 72));
                c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
            }
        }
        ui.pill(c, W - 40 - 190, 22, 190, "⭐", String.valueOf(Math.round(shownStars)), 0xFFFFB300, starPulse);
        if (baby) ui.pill(c, left, state != TITLE ? 98 : 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
    }

    // ---------- 卡片

    void drawStar(Canvas c, float cx, float cy, float r, int color) {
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

    void drawLevelPicker(Canvas c, float cy, float scale) {
        float spacing = 270 * scale;
        c.save();
        rect.set(X(330), Y(cy - 140 * scale), X(1270), Y(cy + 140 * scale));
        c.clipRect(rect);
        for (int i = 0; i <= Math.min(levelCount - 1, unlocked + 1); i++) {
            float d = i - lvShown;
            if (Math.abs(d) > 2.2f) continue;
            float x = 800 + d * spacing + lvNudge * 18;
            float k = (1 - 0.28f * Math.min(1, Math.abs(d))) * scale;
            int a = (int) (255 * (1 - 0.55f * Math.min(1, Math.abs(d))));
            boolean locked = i > unlocked;
            c.save();
            c.scale(k, k, X(x), Y(cy));
            float o = 4 * s;
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
            rect.set(X(x - 115) - o, Y(cy - 105) - o, X(x + 115) + o, Y(cy + 105) + o);
            c.drawRoundRect(rect, 30 * s + o, 30 * s + o, paint);
            int base = locked ? Color.rgb(161, 136, 127) : levelCol;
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
            text.setColor(Color.argb(a, 255, 255, 255));
            text.setTextAlign(Paint.Align.CENTER);
            if (locked) {
                text.setTextSize(70 * s);
                c.drawText("🔒", X(x), Y(cy + 20), text);
            } else {
                String ic = baby ? bIcons[i] : icons[i];
                text.setTextSize((ic.length() > 5 ? 44 : 54) * s);
                c.drawText(ic, X(x), Y(cy - 14), text);
                text.setTextSize(30 * s);
                c.drawText(baby ? bNames[i] : names[i], X(x), Y(cy + 38), text);
                for (int st = 0; st < 3; st++)
                    drawStar(c, x - 44 + st * 44, cy + 70, 17, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
            }
            c.restore();
        }
        c.restore();
        text.setTextSize(56 * scale * s);
        text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
        c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
        text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
        c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
    }

    void drawCard(Canvas c) {
        final int ink = Ui.INK, soft = 0xFF6D5A63;
        String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
        text.setTextAlign(Paint.Align.CENTER);
        if (state == TITLE) {
            ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
            ui.title(c, gameTitle, 800, 210, 74, titleCol);
            drawLevelPicker(c, 370, 1);
            ui.center(c, "⭐ " + totalStars + "　　🎁 " + stickers + "　　📅 " + streak + " 天", 800, 552, 36, ink);
            drawStickerStrip(c, 606);
            ui.button(c, 800, 685, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
            ui.hints(c, 758, mus, snd);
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
            ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
            String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
            float tk = Math.max(0.01f, easeOutBack(overT / 0.4f));
            c.save(); c.scale(tk, tk, X(800), Y(190));
            ui.title(c, title, 800, 212, 70, titleCol);
            c.restore();
            ui.stars(c, 800, 305, earned, 3, overT - 0.2f);
            float sk = easeOutBack((overT - 0.6f - earned * 0.28f - 0.2f) / 0.4f);
            if (sk > 0 && earnedSticker != null) {
                float wig = (float) Math.sin(overT * 3) * 6;
                c.save(); c.rotate(wig, X(800), Y(440)); c.scale(sk, sk, X(800), Y(440));
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(800), Y(440), 70 * s, paint);
                paint.setColor(Color.rgb(255, 248, 225));
                c.drawCircle(X(800), Y(440), 66 * s, paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                c.drawCircle(X(778), Y(414), 14 * s, paint);
                text.setTextSize(84 * s);
                text.setColor(Color.WHITE);
                c.drawText(earnedSticker, X(800), Y(470), text);
                c.restore();
                int al = (int) (255 * clamp01(sk));
                ui.center(c, newDay && streak > 1 ? "🎁 新贴纸！　📅 连续 " + streak + " 天" : "🎁 新贴纸！", 800, 545,
                        30, (ink & 0x00FFFFFF) | (al << 24));
            }
            drawLevelPicker(c, 640, 0.62f);
            ui.hints(c, 760, mus, snd, "OK ▶ 开始");
            ui.endCard(c);
        }
    }

    void drawStickerStrip(Canvas c, float cy) {
        int n = Math.min(stickers, 10);
        if (n == 0) {
            ui.center(c, "🎁 过关送贴纸", 800, cy + 10, 30, 0xFF6D5A63);
            return;
        }
        text.setTextSize(44 * s);
        for (int i = 0; i < n; i++) {
            int idx = (stickers - n + i) % STICKERS.length;
            float x = 800 + (i - (n - 1) / 2f) * 64;
            float bob = (float) Math.sin(time * 2 + i) * 3;
            text.setColor(Color.WHITE);
            c.drawText(STICKERS[idx], X(x), Y(cy + 16 + bob), text);
        }
    }

    // ------------------------------------------------------------ 画图小工具（子类共用）

    /** 圆润的小苹果：深色描边、上亮下暗、高光、小叶子。 */
    void apple(Canvas c, float x, float y, float r, int color) {
        float px = X(x), py = Y(y), rr = r * s;
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(px, py, rr + Math.max(2, rr * 0.07f), paint);
        paint.setColor(Toon.dark(color, 0.82f));
        c.drawCircle(px, py, rr, paint);
        paint.setColor(color);
        c.drawCircle(px, py - rr * 0.08f, rr * 0.9f, paint);
        paint.setColor(Color.argb(150, 255, 255, 255));
        c.drawCircle(px - rr * 0.35f, py - rr * 0.38f, rr * 0.2f, paint);
        paint.setColor(0xFF4E342E);
        rect.set(px - rr * 0.06f, py - rr * 1.25f, px + rr * 0.06f, py - rr * 0.7f);
        c.drawRect(rect, paint);
        paint.setColor(0xFF66BB6A);
        path.reset();
        path.moveTo(px, py - rr * 1.0f);
        path.quadTo(px + rr * 0.5f, py - rr * 1.5f, px + rr * 0.8f, py - rr * 1.0f);
        path.quadTo(px + rr * 0.4f, py - rr * 0.85f, px, py - rr * 1.0f);
        c.drawPath(path, paint);
    }

    /** 软软的草地。 */
    void meadow(Canvas c, float top) {
        paint.setColor(Color.rgb(197, 225, 165));
        path.reset();
        path.moveTo(X(0), Y(900));
        for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(top - 50 * (float) Math.sin(x / 300 + 0.6)));
        path.lineTo(X(W), Y(900)); path.close();
        c.drawPath(path, paint);
        paint.setColor(Color.rgb(156, 204, 101));
        rect.set(X(-200), Y(top + 110), X(1800), Y(top + 510));
        c.drawOval(rect, paint);
    }

    /** 选项泡泡（和数一数同款）：center (x,y)，半径 r≈80，label 可以是数字或汉字。 */
    void bubble(Canvas c, float x, float y, float k, float rot, int al, int color, String label, float size, boolean focus, boolean glow) {
        c.save();
        c.translate(X(x), Y(y));
        c.rotate(rot);
        c.scale(k * s, k * s);
        if (glow) {
            float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
            paint.setColor(Color.argb((int) (al * (0.4f + 0.3f * g)), 255, 241, 118));
            c.drawCircle(0, 0, 100 + 8 * g, paint);
        }
        paint.setColor(Color.argb((int) (al * 0.3f), 0, 0, 0));
        c.drawCircle(4, 8, 82, paint);
        paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (al << 24));
        c.drawCircle(0, 0, 87, paint);
        paint.setColor((Toon.dark(color, 0.82f) & 0x00FFFFFF) | (al << 24));
        c.drawCircle(0, 0, 82, paint);
        paint.setColor((color & 0x00FFFFFF) | (al << 24));
        c.drawCircle(0, -7, 75, paint);
        paint.setColor(Color.argb((int) (al * 0.5f), 255, 255, 255));
        c.drawCircle(-30, -34, 15, paint);
        if (focus) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.argb((int) (al * (0.75f + 0.25f * Math.sin(time * 6))), 255, 255, 255));
            c.drawCircle(0, 0, 90, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        text.setTextSize(size);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Color.argb(al, 255, 255, 255));
        c.drawText(label, 0, size * 0.35f, text);
        c.restore();
    }

    /** 选项上方跳动的小箭头。 */
    void pointer(Canvas c, float x, float y) {
        float bob = (float) Math.sin(time * 5) * 5;
        paint.setColor(Color.rgb(255, 152, 0));
        path.reset();
        path.moveTo(X(x), Y(y - bob));
        path.lineTo(X(x - 20), Y(y - 28 - bob));
        path.lineTo(X(x + 20), Y(y - 28 - bob));
        path.close();
        c.drawPath(path, paint);
    }
}
