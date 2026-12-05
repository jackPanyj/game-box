package com.jack.tvenglish;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
import java.util.Random;

/**
 * 英语课本：单元卡片 → 玩法卡片 → 一轮 → 结算卡片，加暂停卡片。
 * 玩法：听音选图、看图选词、拼单词、小对话、磨耳朵（每种是一个 Play 子类，放在 plays[] 里）。
 * 返回键逐级后退：答题 → 暂停卡片 → 玩法卡片 → 单元卡片 → 退出。读音在返回、离开答题、onPause 时立即停。
 * 存档 getSharedPreferences("english")：unit（单元号）、mode（玩法）、star_<单元号>_<玩法>[_baby]（最好成绩）。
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
        static final int UNIT_CARD = 0, MODE_CARD = 1, PLAY = 2, PAUSE = 3, RESULT = 4;
        static final int NMODE = 5;
        static final String[] MODE_NAME = {"听音选图", "看图选词", "拼单词", "小对话", "磨耳朵"};
        /** 计星星的玩法（磨耳朵不计分）。 */
        static final boolean[] SCORED = {true, true, true, true, false};
        static final int SCORED_MAX = 12;
        /** 单元图标用一张自己画的图（课文里的 🪁、🧑‍🤝‍🧑 是新 emoji，Android 9 显示不了）。 */
        static final String[] UNIT_PIC = {"good_morning", "pencil_box", "kite", "face", "apple", "cake"};
        static final int ACCENT = 0xFF5C6BC0, ACCENT_DARK = 0xFF3949AB, INK = 0xFF3B2A2F, SOFT = 0xFF6D5A63;
        static final String[] HINT_M = {"▲ 音乐 关", "▲ 音乐 开"}, HINT_S = {"▼ 音效 关", "▼ 音效 开"};

        private final SharedPreferences prefs;
        final Ui ui = new Ui();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        Speech speech;
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;
        int state = UNIT_CARD;
        float cardT, time, s = 1;
        final Random rnd = new Random();
        final boolean baby = KidCare.baby();
        private final String suf = baby ? "_baby" : "";
        private final Critter mascot = Critter.bunny();

        // 课文
        final List<Unit> units = new ArrayList<Unit>();
        private int[][] best = new int[0][NMODE];
        private String[] unitTitle = new String[0], unitStarStr = new String[0];
        int unitSel, unitIdx, mode, modeSel;
        Unit unit;
        private Unit loaded;
        private float[] unitK = new float[0];
        private final float[] modeK = new float[NMODE];
        private int warmFrames;

        // 玩法：下标就是 Quiz 的玩法常量。null = 还没做（玩法卡片上灰着，选了提示“马上就来”）
        final Play[] plays = new Play[NMODE];
        Play play;

        // 结算
        private int rating;
        private boolean newBest, earFinished;
        private float toastT = 9;
        private String toast = "";

        // 画廊调试模式（intent 带 gallery=true，可选 page=N 从第 N 页开始，0 起）：网格显示全部 pic 图和 key，◀▶ 翻页
        private static final int G_COLS = 6, G_ROWS = 3, G_PER = G_COLS * G_ROWS;
        private final boolean gallery;
        private final List<Item> galleryItems = new ArrayList<Item>();
        private int page;
        private float pageT = 1, pageDir;
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] hint3 = new String[3], hint2 = new String[2];

        GameView(Context context, boolean gallery, int startPage) {
            super(context);
            this.gallery = gallery;
            prefs = context.getSharedPreferences("english", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            try {
                InputStream in = context.getAssets().open("tvenglish/content.txt");
                Lessons L = Lessons.parse(in);
                in.close();
                units.addAll(L.units);
            } catch (Exception e) {
                android.util.Log.e("EnglishActivity", "cannot load content", e);
            }
            int nu = units.size();
            best = new int[nu][NMODE];
            unitTitle = new String[nu];
            unitStarStr = new String[nu];
            unitK = new float[nu];
            for (int i = 0; i < nu; i++) {
                Unit u = units.get(i);
                unitTitle[i] = "Unit " + u.no;
                for (int m = 0; m < NMODE; m++) best[i][m] = prefs.getInt(starKey(u.no, m), 0);
                refreshUnitStars(i);
            }
            int savedUnit = prefs.getInt("unit", 1);
            for (int i = 0; i < nu; i++) if (units.get(i).no == savedUnit) unitSel = i;
            unitIdx = unitSel;
            if (nu > 0) unit = units.get(unitIdx);
            modeSel = Math.max(0, Math.min(NMODE - 1, prefs.getInt("mode", 0)));
            mode = modeSel;
            if (gallery) {
                state = PLAY;
                for (Unit u : units) for (Item i : u.items) if (i.pic) galleryItems.add(i);
                page = Math.max(0, Math.min(startPage, (galleryItems.size() - 1) / G_PER));
            } else {
                speech = new Speech(context);
            }
            plays[Quiz.LISTEN] = new ChoicePlay(this, true);
            plays[Quiz.PICK_WORD] = new ChoicePlay(this, false);
            plays[Quiz.EAR] = new EarPlay(this);
            plays[Quiz.SPELL] = new SpellPlay(this);
            plays[Quiz.TALK] = new TalkPlay(this);
            advanceDelay();
            earGap();
            mascot.pose = Toon.HAPPY;
        }

        String starKey(int unitNo, int m) { return "star_" + unitNo + "_" + m + suf; }

        private void refreshUnitStars(int i) {
            int sum = 0;
            for (int m = 0; m < NMODE; m++) if (SCORED[m]) sum += best[i][m];
            unitStarStr[i] = sum + "/" + SCORED_MAX;
        }

        // 调参（家长）：值随时可在面板里改，用到时再取
        float advanceDelay() { return Tune.f("advance", "答对后停多久(秒)", 0.9f, 0.3f, 3f, 0.1f); }
        float earGap() { return Tune.f("ear_gap", "磨耳朵每个词停顿(秒)", 1.0f, 0.3f, 4f, 0.1f); }

        void onLeave() {
            hidden = true;
            if (speech != null) speech.stop();
            if (state == PLAY && !gallery) { if (play != null) play.stop(); state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        /** 先停再读，连按也不会叠在一起：say() 自己会先停掉正在读的段落和排着的队列（不用先 stop()，免得音乐压低一松一紧）。 */
        void speak(String... paths) {
            if (speech != null) speech.say(paths);
        }

        boolean speaking() { return speech != null && speech.busy(); }

        // ------------------------------------------------------------ 流程

        private void enterUnit() {
            unitIdx = unitSel;
            unit = units.get(unitIdx);
            prefs.edit().putInt("unit", unit.no).apply();
            if (loaded != unit && speech != null) { speech.loadUnit(unit); loaded = unit; }
            // 标题卡 30 帧后的预热可能被很快按 OK 跳过：这里补一次（已做过就是空操作）
            Pics.warm();
            Scenes.warm();
            modeSel = mode;
            state = MODE_CARD; cardT = 0;
            sound(Sfx.START);
        }

        private void startPlay(int m) {
            if (plays[m] == null) {
                toast = "马上就来"; toastT = 0;
                sound(Sfx.MISS);
                return;
            }
            mode = m;
            prefs.edit().putInt("mode", m).apply();
            play = plays[m];
            state = PLAY; cardT = 0;
            ui.fx.clear();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            play.start();
        }

        private void toMode() {
            if (speech != null) speech.stop();
            if (play != null) play.stop();
            if (music != null) music.pause();
            state = MODE_CARD; cardT = 0; modeSel = mode;
        }

        private void toUnit() {
            if (speech != null) speech.stop();
            state = UNIT_CARD; cardT = 0; unitSel = unitIdx;
        }

        /** 一轮答完：按第一次就答对的比例给星星，存最好成绩。 */
        void finishRound(int firstRight, int total) {
            if (speech != null) speech.stop();
            rating = Quiz.stars(firstRight, total);
            newBest = rating > best[unitIdx][mode];
            if (newBest) {
                best[unitIdx][mode] = rating;
                prefs.edit().putInt(starKey(unit.no, mode), rating).apply();
                refreshUnitStars(unitIdx);
            }
            earFinished = false;
            showResult();
        }

        /** 磨耳朵放完：温和的结束卡片，不给星星。 */
        void finishEar() {
            if (speech != null) speech.stop();
            earFinished = true; newBest = false;
            showResult();
        }

        private void showResult() {
            if (play != null) play.stop();
            state = RESULT; cardT = -0.2f;
            android.util.Log.d("EnglishActivity", "result unit=" + unit.no + " mode=" + mode + " stars=" + (earFinished ? 0 : rating) + " best=" + best[unitIdx][mode]);
            if (music != null) music.pause();
            sound(Sfx.OVER);
            mascot.pose = earFinished || rating >= 2 ? Toon.HAPPY : Toon.IDLE;
            for (int i = 0; i < 30; i++) ui.fx.burst(200 + rnd.nextFloat() * 1200, 120 + rnd.nextFloat() * 260, 0xFFFFCA28, 1, i % 3 == 0 ? Ui.Fx.CONFETTI : Ui.Fx.STAR);
        }

        // ------------------------------------------------------------ 输入

        static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        /** 返回 true 表示该退出了。 */
        boolean back() {
            if (gallery) return true;
            switch (state) {
                case PLAY:
                    if (speech != null) speech.stop();
                    if (play != null) play.stop();
                    state = PAUSE; cardT = 0;
                    if (music != null) music.pause();
                    sound(Sfx.CLICK);
                    return false;
                case PAUSE:
                case RESULT:
                    toMode(); sound(Sfx.CLICK);
                    return false;
                case MODE_CARD:
                    toUnit(); sound(Sfx.CLICK);
                    return false;
                default:
                    return true;
            }
        }

        boolean keyDown(int k) {
            if (gallery) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int pages = Math.max(1, (galleryItems.size() + G_PER - 1) / G_PER);
                    int d = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                    page = (page + d + pages) % pages;
                    pageT = 0; pageDir = d;
                    return true;
                }
                return false;
            }
            if (state == PLAY) return play != null && play.key(k);
            boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK);
                if (music != null && !musicOn) music.pause();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK);
                return true;
            }
            if (units.isEmpty()) return false;
            switch (state) {
                case UNIT_CARD:
                    if (left || right) { unitSel = (unitSel + (right ? 1 : -1) + units.size()) % units.size(); sound(Sfx.MOVE); return true; }
                    if (isOk(k) && cardT > 0.2f) { enterUnit(); return true; }
                    break;
                case MODE_CARD:
                    if (left || right) { modeSel = (modeSel + (right ? 1 : -1) + NMODE) % NMODE; sound(Sfx.MOVE); return true; }
                    if (isOk(k) && cardT > 0.2f) { startPlay(modeSel); return true; }
                    break;
                case PAUSE:
                    if (isOk(k)) {
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        if (play != null) play.resume();
                        return true;
                    }
                    if (left) { toMode(); sound(Sfx.CLICK); return true; }
                    break;
                case RESULT:
                    if (isOk(k) && cardT > 0.4f) { startPlay(mode); return true; }
                    if (left) { toMode(); sound(Sfx.CLICK); return true; }
                    break;
            }
            return false;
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
            toastT = Math.min(9, toastT + dt);
            pageT = Math.min(1, pageT + dt / 0.35f);
            // 单元卡片出来后预热图片（Toon / Critter 懒建约 130 ms，只做一次；卡片升起动画结束后再做，免得卡一下）
            if (!gallery && state == UNIT_CARD && warmFrames < 30 && ++warmFrames == 30) { Pics.warm(); Scenes.warm(); }
            for (int i = 0; i < unitK.length; i++) unitK[i] = Ui.approach(unitK[i], state == UNIT_CARD && i == unitSel ? 1 : 0, 12, dt);
            for (int i = 0; i < NMODE; i++) modeK[i] = Ui.approach(modeK[i], state == MODE_CARD && i == modeSel ? 1 : 0, 12, dt);
            if (state == PLAY && play != null && dt > 0) play.update(dt);
            if (state == RESULT) mascot.update(dt);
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
            if (gallery) drawGallery(c);
            else {
                if ((state == PLAY || state == PAUSE || state == RESULT) && play != null) {
                    play.draw(c);
                    if (baby) ui.pill(c, 40, 22, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0);
                }
                if (state != RESULT) ui.fx.draw(c);
                if (state != PLAY && cardT > 0) drawCard(c);
                if (state == RESULT) ui.fx.draw(c);
                drawToast(c);
            }
            Tune.draw(c, w, h);
        }

        private void drawToast(Canvas c) {
            if (toastT > 1.6f) return;
            float a = toastT < 1.2f ? 1 : 1 - Ui.outCubic((toastT - 1.2f) / 0.4f);
            float k = Ui.outBack(toastT / 0.3f);
            c.save();
            c.scale(k, k, ui.X(W / 2), ui.Y(H - 110));
            int col = Color.argb((int) (235 * a), 255, 112, 67);
            ui.panel(c, W / 2 - 200, H - 150, W / 2 + 200, H - 70, 40, col);
            ui.label(c, toast, W / 2, H - 96, 44, Color.argb((int) (255 * a), 255, 255, 255), 0, Paint.Align.CENTER);
            c.restore();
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

        /** 文字放不下就缩小字号（虚拟坐标）：返回能放进 maxW 的字号。 */
        float fit(String str, float size, float maxW) {
            ui.text.setTextSize(size * s);
            float w = ui.text.measureText(str) / s;
            return w > maxW ? size * maxW / w : size;
        }

        void emoji(Canvas c, String e, float x, float y, float size) {
            tp.setTextSize(size * s);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(Color.BLACK);
            c.drawText(e, ui.X(x), ui.Y(y + size * 0.35f), tp);
        }

        private String[] hints(String a) {
            if (a == null) { hint2[0] = HINT_M[musicOn ? 1 : 0]; hint2[1] = HINT_S[soundOn ? 1 : 0]; return hint2; }
            hint3[0] = a; hint3[1] = HINT_M[musicOn ? 1 : 0]; hint3[2] = HINT_S[soundOn ? 1 : 0];
            return hint3;
        }

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            float cx = W / 2;
            if (state == UNIT_CARD) {
                float top = H / 2 - 390;
                ui.beginCard(c, t, 1540, 780, 0xFFFB8C00);
                ui.title(c, "英语课本", cx, top + 118, 92, ACCENT_DARK);
                int n = units.size();
                for (int i = 0; i < n; i++) drawUnitTile(c, cx + (i - (n - 1) / 2f) * 244, top + 405, i);
                ui.center(c, "◀ ▶ 选单元　　OK 进入", cx, top + 652, 36, SOFT);
                ui.hints(c, top + 720, hints(baby ? "👶 宝宝模式" : null));
                ui.endCard(c);
            } else if (state == MODE_CARD) {
                float top = H / 2 - 390;
                ui.beginCard(c, t, 1540, 780, ACCENT);
                // 标题一行（图标 + Unit N + 中文名）整体居中
                ui.text.setTextSize(72 * s);
                float w1 = ui.text.measureText(unitTitle[unitIdx]) / s;
                ui.text.setTextSize(52 * s);
                float w2 = ui.text.measureText(unit.zh) / s;
                float x0 = cx - (110 + 24 + w1 + 44 + w2) / 2;
                Pics.draw(c, UNIT_PIC[Math.min(unitIdx, UNIT_PIC.length - 1)], ui.X(x0 + 55), ui.Y(top + 100), 110 * s);
                ui.label(c, unitTitle[unitIdx], x0 + 134, top + 125, 72, ACCENT_DARK, Color.WHITE, Paint.Align.LEFT);
                ui.label(c, unit.zh, x0 + 134 + w1 + 44, top + 120, 52, SOFT, 0, Paint.Align.LEFT);
                for (int i = 0; i < NMODE; i++) drawModeTile(c, cx + (i - 2) * 284, top + 400, i);
                ui.center(c, "◀ ▶ 选玩法　　OK 开始　　返回 换单元", cx, top + 652, 36, SOFT);
                ui.hints(c, top + 720, hints(baby ? "👶 宝宝模式" : null));
                ui.endCard(c);
            } else if (state == PAUSE) {
                float top = H / 2 - 280;
                ui.beginCard(c, t, 900, 560, 0xFF42A5F5);
                ui.title(c, "休息一下", cx, top + 130, 80, 0xFF1E88E5);
                drawModeIcon(c, mode, cx - 230, top + 265, 1.1f);
                ui.center(c, MODE_NAME[mode], cx - 230, top + 425, 40, INK);
                ui.button(c, cx + 130, top + 258, 320, 80, "OK ▶ 继续", 0xFF4CAF50, 1);
                ui.button(c, cx + 130, top + 358, 320, 80, "◀ 换个玩法", 0xFF42A5F5, 0);
                ui.hints(c, top + 490, hints(null));
                ui.endCard(c);
            } else if (state == RESULT) {
                float top = H / 2 - 300;
                ui.beginCard(c, t, 1000, 600, 0xFF7CB342);
                mascot.draw(c, ui.X(cx - 390), ui.Y(top + 420), 160 * s);
                if (earFinished) {
                    ui.title(c, "听完啦！", cx, top + 130, 90, 0xFFFF7043);
                    emoji(c, "🎧", cx, top + 250, 120);
                    ui.button(c, cx - 150, top + 455, 280, 84, "OK 再听一遍", 0xFF4CAF50, 1);
                } else {
                    ui.title(c, rating == 3 ? "真棒！" : rating == 2 ? "很好！" : "加油！", cx, top + 130, 90, 0xFFFF7043);
                    c.save();
                    c.scale(1.4f, 1.4f, ui.X(cx), ui.Y(top + 260));
                    ui.stars(c, cx, top + 260, rating, 3, cardT - 0.1f);
                    c.restore();
                    if (newBest) ui.center(c, "新纪录！", cx, top + 375, 38, 0xFFFF9800);
                    ui.button(c, cx - 150, top + 455, 280, 84, "OK 再玩一次", 0xFF4CAF50, 1);
                }
                ui.button(c, cx + 150, top + 455, 280, 84, "◀ 换个玩法", 0xFF42A5F5, 0);
                ui.hints(c, top + 555, hints(null));
                ui.endCard(c);
            }
        }

        private void drawUnitTile(Canvas c, float tx, float ty, int i) {
            float f = unitK[i];
            float k = 1 + 0.1f * Ui.outBack(f);
            float bob = i == unitSel && state == UNIT_CARD ? (float) Math.sin(time * 4) * 5 : 0;
            c.save();
            c.scale(k, k, ui.X(tx), ui.Y(ty));
            c.translate(0, -bob * s);
            if (f > 0.02f) {
                ui.p.setColor(Color.argb((int) (120 * f), 255, 152, 0));
                ui.rf.set(ui.X(tx - 124), ui.Y(ty - 174), ui.X(tx + 124), ui.Y(ty + 174));
                c.drawRoundRect(ui.rf, 44 * s, 44 * s, ui.p);
            }
            ui.panel(c, tx - 110, ty - 160, tx + 110, ty + 160, 34, f > 0.5f ? 0xFFFFF8E1 : 0xFFF1F3F6);
            Pics.draw(c, UNIT_PIC[Math.min(i, UNIT_PIC.length - 1)], ui.X(tx), ui.Y(ty - 62), 150 * s);
            ui.center(c, unitTitle[i], tx, ty + 56, 40, ACCENT_DARK);
            String zh = units.get(i).zh;
            ui.center(c, zh, tx, ty + 100, fit(zh, 32, 196), SOFT);
            ui.star(c, tx - 56, ty + 128, 17, true, 0);
            ui.label(c, unitStarStr[i], tx - 32, ty + 140, 32, 0xFFFF8F00, 0, Paint.Align.LEFT);
            c.restore();
        }

        private void drawModeTile(Canvas c, float tx, float ty, int m) {
            float f = modeK[m];
            boolean ready = plays[m] != null;
            float k = 1 + 0.1f * Ui.outBack(f);
            float bob = m == modeSel && state == MODE_CARD ? (float) Math.sin(time * 4) * 5 : 0;
            c.save();
            c.scale(k, k, ui.X(tx), ui.Y(ty));
            c.translate(0, -bob * s);
            if (f > 0.02f) {
                ui.p.setColor(Color.argb((int) (120 * f), 255, 152, 0));
                ui.rf.set(ui.X(tx - 136), ui.Y(ty - 184), ui.X(tx + 136), ui.Y(ty + 184));
                c.drawRoundRect(ui.rf, 46 * s, 46 * s, ui.p);
            }
            ui.panel(c, tx - 122, ty - 170, tx + 122, ty + 170, 36, !ready ? 0xFFE3E3E3 : f > 0.5f ? 0xFFFFF8E1 : 0xFFF1F3F6);
            drawModeIcon(c, m, tx, ty - 60, 1);
            ui.center(c, MODE_NAME[m], tx, ty + 72, 42, ready ? INK : 0xFF9E9E9E);
            if (SCORED[m]) {
                for (int i = 0; i < 3; i++) ui.star(c, tx + (i - 1) * 46, ty + 122, 19, i < best[unitIdx][m], 0);
            } else {
                ui.center(c, "♪ ♪ ♪", tx, ty + 136, 36, 0xFF7E8CE0);
            }
            if (!ready) {
                ui.p.setColor(0xFFFF7043);
                ui.rf.set(ui.X(tx - 90), ui.Y(ty - 194), ui.X(tx + 90), ui.Y(ty - 150));
                c.drawRoundRect(ui.rf, 22 * s, 22 * s, ui.p);
                ui.center(c, "马上就来", tx, ty - 161, 30, Color.WHITE);
            }
            c.restore();
        }

        /** 玩法图标（虚拟坐标中心 cx, cy，约 180 见方 × k）。 */
        void drawModeIcon(Canvas c, int m, float cx, float cy, float k) {
            switch (m) {
                case Quiz.LISTEN:
                    Pics.draw(c, "apple", ui.X(cx + 30 * k), ui.Y(cy + 18 * k), 120 * k * s);
                    emoji(c, "🔊", cx - 48 * k, cy - 36 * k, 64 * k);
                    break;
                case Quiz.PICK_WORD:
                    Pics.draw(c, "cat", ui.X(cx), ui.Y(cy - 22 * k), 110 * k * s);
                    ui.panel(c, cx - 62 * k, cy + 36 * k, cx + 62 * k, cy + 84 * k, 18 * k, Color.WHITE);
                    ui.center(c, "cat", cx, cy + 74 * k, 40 * k, ACCENT_DARK);
                    break;
                case Quiz.SPELL:
                    for (int i = 0; i < 3; i++) {
                        float x = cx + (i - 1) * 58 * k, y = cy + (i == 1 ? -14 : 8) * k;
                        ui.panel(c, x - 26 * k, y - 30 * k, x + 26 * k, y + 30 * k, 12 * k, i == 1 ? 0xFFFFCA28 : 0xFF81C784);
                        ui.center(c, i == 0 ? "p" : i == 1 ? "e" : "n", x, y + 16 * k, 44 * k, Color.WHITE);
                    }
                    break;
                case Quiz.TALK:
                    // 两个对话气泡（自己画：电视上的 💬 自带三个点，会和字叠在一起）
                    ui.panel(c, cx - 82 * k, cy - 68 * k, cx + 30 * k, cy - 8 * k, 26 * k, 0xFF81D4FA);
                    ui.center(c, "Hi!", cx - 26 * k, cy - 24 * k, 38 * k, Color.WHITE);
                    ui.panel(c, cx - 22 * k, cy + 6 * k, cx + 86 * k, cy + 66 * k, 26 * k, 0xFFFFCC80);
                    ui.center(c, "Hello!", cx + 32 * k, cy + 49 * k, 30 * k, Color.WHITE);
                    break;
                default:
                    emoji(c, "🎧", cx, cy - 4 * k, 110 * k);
                    break;
            }
        }

        /** 本轮进度：一排小圆点，第一次就答对的变成金星。位置固定。 */
        void drawProgress(Canvas c, int total, int done, boolean[] gold, boolean currentDone) {
            float gap = 44, x0 = W - 64 - (total - 1) * gap, cy = 54;
            ui.panel(c, x0 - 34, cy - 32, W - 30, cy + 32, 32, ACCENT);
            for (int i = 0; i < total; i++) {
                float x = x0 + i * gap;
                boolean d = i < done || (i == done && currentDone);
                if (d) {
                    if (gold[i]) ui.star(c, x, cy, 16, true, 0);
                    else { ui.p.setColor(0xFFB3E5FC); c.drawCircle(ui.X(x), ui.Y(cy), 12 * s, ui.p); }
                } else if (i == done) {
                    float kk = 1 + 0.15f * (float) Math.sin(time * 6);
                    ui.p.setColor(Color.WHITE);
                    c.drawCircle(ui.X(x), ui.Y(cy), 12 * kk * s, ui.p);
                } else {
                    ui.p.setColor(Color.argb(110, 255, 255, 255));
                    c.drawCircle(ui.X(x), ui.Y(cy), 11 * s, ui.p);
                }
            }
        }

        /** 挤压回弹：t 秒（0 开始），返回 x 方向的缩放增量（y 方向用相反数）。阻尼振荡，自带缓动。 */
        static float squash(float t) {
            if (t < 0 || t > 0.7f) return 0;
            float p = t / 0.7f;
            return (float) (Math.sin(p * Math.PI * 3) * Math.pow(1 - p, 1.6)) * 0.2f;
        }

        /** 晃一下：返回 x 偏移（虚拟像素），幅度按 (1-p)² 收小。 */
        static float shake(float t) {
            if (t < 0 || t > 0.5f) return 0;
            float p = t / 0.5f;
            return (float) Math.sin(t * 42) * 22 * (1 - p) * (1 - p);
        }
    }

    // ================================================================ 玩法

    /**
     * 一种玩法。GameView 负责卡片、暂停、结算；玩法只管答题画面。
     * 新玩法（Task 10 的拼单词、小对话）：继承 Play，在 GameView 构造里放进 plays[Quiz.X]。
     * 一轮结束调 g.finishRound(第一次就答对的题数, 总题数)。读音一律走 g.speak(...)（先停再读）。
     */
    abstract static class Play {
        final GameView g;
        Play(GameView g) { this.g = g; }
        /** 开始新的一轮（g.unit 是当前单元，读音已加载）。 */
        abstract void start();
        /** 答题中的按键（返回键由 GameView 处理）。 */
        abstract boolean key(int k);
        abstract void update(float dt);
        abstract void draw(Canvas c);
        /** 从暂停卡片按 OK 回来（用户主动继续，可以重读题目）。 */
        void resume() { }
        /** 离开答题画面（暂停、换玩法、结算、onPause）：读音已经停了，这里取消自己排着的读音。 */
        void stop() { }
    }

    /** 听音选图（pictures = true）和看图选词（false）。 */
    static final class ChoicePlay extends Play {
        private final boolean pictures;
        private List<Question> qs = new ArrayList<Question>();
        private Question q;
        private int qi, sel, answered, firstRight;
        private boolean firstTry, pendingSay;
        private final boolean[] gold = new boolean[Quiz.ROUND + 4];
        private final float[] focus = new float[4], shakeT = new float[4];
        private float qT, doneT, pokeT = 9;
        private String targetPath = "";
        private final String[] optPath = new String[4];
        private final float[] pt = new float[2];

        ChoicePlay(GameView g, boolean pictures) { super(g); this.pictures = pictures; }

        @Override
        void start() {
            qs = Quiz.round(g.unit, pictures ? Quiz.LISTEN : Quiz.PICK_WORD, g.baby, g.rnd);
            qi = 0; firstRight = 0;
            for (int i = 0; i < gold.length; i++) gold[i] = false;
            show(0);
        }

        private void show(int i) {
            qi = i;
            q = qs.get(i);
            sel = -1; answered = -1; firstTry = true;
            qT = 0; doneT = 0; pokeT = 9;
            for (int n = 0; n < 4; n++) { focus[n] = 0; shakeT[n] = 9; }
            targetPath = "en/" + q.target.id;
            for (int n = 0; n < q.options.length && n < 4; n++) optPath[n] = "en/" + q.options[n].id;
            pendingSay = pictures;   // 听音选图：选项弹出来后自动读
            int ans = 0;
            StringBuilder ids = new StringBuilder();
            for (int n = 0; n < q.options.length; n++) { if (q.options[n] == q.target) ans = n; ids.append(' ').append(q.options[n].id); }
            android.util.Log.d("EnglishActivity", "question " + (i + 1) + " target=" + q.target.id + " answer=" + ans + " of " + q.options.length + ":" + ids);
        }

        @Override
        void resume() { if (pictures && answered < 0) g.speak(targetPath); }

        @Override
        void stop() { pendingSay = false; }

        @Override
        boolean key(int k) {
            int n = Math.min(4, q.options.length);
            // 选项还没弹出来时不理 ◀▶ / OK（免得连按把下一题直接答掉）
            boolean lr = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if ((lr || GameView.isOk(k)) && qT < (pictures ? 0.35f : 0.55f)) return true;
            if (lr) {
                if (answered >= 0) return true;
                int d = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                sel = sel < 0 ? (d > 0 ? 0 : n - 1) : (sel + d + n) % n;
                g.sound(Sfx.MOVE);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                if (answered < 0) replay();
                return true;
            }
            if (GameView.isOk(k)) {
                if (answered >= 0) return true;
                if (sel < 0) replay(); else answer(sel);
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        /** ▲ / 没选东西时按 OK：听音选图再读一遍；看图选词读当前选中的词（没选就让大图弹一下）。 */
        private void replay() {
            pendingSay = false;
            if (pictures) g.speak(targetPath);
            else if (sel >= 0) g.speak(optPath[sel]);
            else { pokeT = 0; g.sound(Sfx.POP); }
        }

        private void answer(int i) {
            pendingSay = false;
            if (q.options[i] == q.target) {
                answered = i; doneT = 0;
                if (firstTry) { firstRight++; gold[qi] = true; }
                g.sound(Sfx.GOLD);
                float[] p = optCenter(i);
                g.ui.fx.burst(p[0], p[1] - 40, 0xFFFFCA28, 16);
                if (!pictures) { pokeT = 0; g.ui.fx.burst(800, 300, 0xFFFFCA28, 10); }
                g.speak(targetPath);
            } else {
                firstTry = false;
                shakeT[i] = 0;
                g.sound(Sfx.MISS);
                g.speak(targetPath);
            }
        }

        @Override
        void update(float dt) {
            qT += dt; pokeT += dt;
            int n = Math.min(4, q.options.length);
            for (int i = 0; i < n; i++) {
                focus[i] = Ui.approach(focus[i], i == sel || i == answered ? 1 : 0, 14, dt);
                shakeT[i] += dt;
            }
            if (pendingSay && qT >= 0.45f) { pendingSay = false; g.speak(targetPath); }
            if (answered >= 0) {
                doneT += dt;
                if (doneT >= g.advanceDelay() && !g.speaking()) {
                    if (qi + 1 >= qs.size()) g.finishRound(firstRight, qs.size());
                    else show(qi + 1);
                }
            }
        }

        /** 选项中心（虚拟坐标），写进复用的 pt。 */
        private float[] optCenter(int i) {
            int n = Math.min(4, q.options.length);
            if (pictures) {
                float size = n <= 2 ? 380 : 310, gap = n <= 2 ? 140 : 40;
                pt[0] = 800 + (i - (n - 1) / 2f) * (size + gap);
                pt[1] = 590;
            } else {
                float bw = n <= 2 ? 460 : 340, gap = n <= 2 ? 80 : 26;
                pt[0] = 800 + (i - (n - 1) / 2f) * (bw + gap);
                pt[1] = 735;
            }
            return pt;
        }

        @Override
        void draw(Canvas c) {
            Ui ui = g.ui;
            float s = g.s;
            g.drawProgress(c, qs.size(), qi, gold, answered >= 0);
            int n = Math.min(4, q.options.length);
            if (pictures) {
                // 上面：喇叭（读的时候一圈圈波纹）
                float k0 = Ui.outBack(qT / 0.35f);
                float sx = 800, sy = 215;
                c.save();
                c.scale(k0, k0, ui.X(sx), ui.Y(sy));
                if (g.speaking()) {
                    for (int r = 0; r < 3; r++) {
                        float ph = (g.time * 1.2f + r / 3f) % 1f;
                        ui.p.setColor(Color.argb((int) (150 * (1 - ph)), 255, 255, 255));
                        c.drawCircle(ui.X(sx), ui.Y(sy), (95 + ph * 80) * s, ui.p);
                    }
                }
                ui.panel(c, sx - 95, sy - 95, sx + 95, sy + 95, 95, 0xFFFFB74D);
                g.emoji(c, "🔊", sx, sy - 6, 96);
                c.restore();
                ui.label(c, "▲ 再听", sx + 130, sy + 14, 36, GameView.SOFT, Color.WHITE, Paint.Align.LEFT);
                float size = n <= 2 ? 380 : 310;
                for (int i = 0; i < n; i++) {
                    float[] p = optCenter(i);
                    drawPicOption(c, i, p[0], p[1], size);
                }
            } else {
                // 上面：大图
                float bx = 800, by = 330, bs = 420;
                float k0 = Ui.outBack(qT / 0.4f);
                float sq = GameView.squash(pokeT);
                c.save();
                c.scale(k0 * (1 + sq), k0 * (1 - sq), ui.X(bx), ui.Y(by + bs / 2));
                ui.panel(c, bx - bs / 2, by - bs / 2 + 20, bx + bs / 2, by + bs / 2 - 20, 40, Color.WHITE);
                Pics.draw(c, q.target.id, ui.X(bx), ui.Y(by), (bs - 60) * s);
                c.restore();
                for (int i = 0; i < n; i++) {
                    float[] p = optCenter(i);
                    drawWordOption(c, i, p[0], p[1], n <= 2 ? 460 : 340, 130);
                }
            }
        }

        private void drawPicOption(Canvas c, int i, float cx, float cy, float size) {
            Ui ui = g.ui;
            float s = g.s;
            float pop = Ui.outBack((qT - 0.06f * i) / 0.35f);
            if (pop <= 0.01f) return;
            float f = focus[i];
            float k = pop * (1 + 0.08f * Ui.outBack(f));
            float sq = i == answered ? GameView.squash(doneT) : 0;
            float hop = i == answered ? -40 * (float) Math.sin(Math.PI * Ui.clamp(doneT / 0.45f)) : 0;
            float dx = GameView.shake(shakeT[i]);
            float half = size / 2;
            c.save();
            c.translate(dx * s, hop * s);
            c.scale(k * (1 + sq), k * (1 - sq), ui.X(cx), ui.Y(cy + half));
            if (f > 0.02f) {
                ui.p.setColor(i == answered ? Color.argb((int) (170 * f), 129, 199, 132) : Color.argb((int) (150 * f), 255, 152, 0));
                ui.rf.set(ui.X(cx - half - 16), ui.Y(cy - half - 16), ui.X(cx + half + 16), ui.Y(cy + half + 16));
                c.drawRoundRect(ui.rf, 52 * s, 52 * s, ui.p);
            }
            int col = i == answered ? 0xFFE8F5E9 : shakeT[i] < 1.2f ? 0xFFFFEBEE : f > 0.5f ? 0xFFFFF8E1 : Color.WHITE;
            ui.panel(c, cx - half, cy - half, cx + half, cy + half, 40, col);
            Pics.draw(c, q.options[i].id, ui.X(cx), ui.Y(cy), (size - 50) * s);
            c.restore();
        }

        private void drawWordOption(Canvas c, int i, float cx, float cy, float bw, float bh) {
            Ui ui = g.ui;
            float s = g.s;
            float pop = Ui.outBack((qT - 0.2f - 0.06f * i) / 0.35f);
            if (pop <= 0.01f) return;
            float f = focus[i];
            float k = pop * (1 + 0.08f * Ui.outBack(f));
            float sq = i == answered ? GameView.squash(doneT) : 0;
            float dx = GameView.shake(shakeT[i]);
            c.save();
            c.translate(dx * s, 0);
            c.scale(k * (1 + sq), k * (1 - sq), ui.X(cx), ui.Y(cy + bh / 2));
            if (f > 0.02f) {
                ui.p.setColor(i == answered ? Color.argb((int) (170 * f), 129, 199, 132) : Color.argb((int) (150 * f), 255, 152, 0));
                ui.rf.set(ui.X(cx - bw / 2 - 14), ui.Y(cy - bh / 2 - 14), ui.X(cx + bw / 2 + 14), ui.Y(cy + bh / 2 + 14));
                c.drawRoundRect(ui.rf, (bh / 2 + 14) * s, (bh / 2 + 14) * s, ui.p);
            }
            int col = i == answered ? 0xFF66BB6A : shakeT[i] < 1.2f ? 0xFFEF9A9A : f > 0.5f ? 0xFFFF9800 : 0xFF7986CB;
            ui.panel(c, cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, bh / 2, col);
            String w = q.options[i].en;
            float fs = g.fit(w, 66, bw - 70);   // ice cream / pencil box / Good morning! 放不下就缩小（检查点 3）
            ui.label(c, w, cx, cy + fs * 0.36f, fs, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            c.restore();
        }
    }

    /** 磨耳朵：一张张自动放，英文、中文、再英文，读完停一下翻下一张。◀▶ 手动翻，OK 暂停 / 继续。不计分。 */
    static final class EarPlay extends Play {
        private List<Question> qs = new ArrayList<Question>();
        private int idx;
        private boolean paused, pendingSay;
        private float holdT, slideT = 1, slideDir, enBounce = 9, showT;
        private String lastCur;
        private String progStr = "";
        private final String[] paths = new String[3];
        /** 短句没有自己的图时，借句子里出现的那个图词（I want some water. → water），没有就画对话气泡。 */
        private String phrasePic;

        EarPlay(GameView g) { super(g); }

        static String picFor(Unit u, Item t) {
            if (t.pic) return t.id;
            String norm = " " + t.en.toLowerCase().replaceAll("[^a-z' ]", " ").replaceAll(" +", " ") + " ";
            for (Item i : u.items) {
                if (!i.pic) continue;
                String w = i.en.toLowerCase();
                if (norm.contains(" " + w + " ") || norm.contains(" " + w + "s ") || norm.contains(" " + w + "es ")) return i.id;
            }
            return null;
        }

        @Override
        void start() {
            qs = Quiz.round(g.unit, Quiz.EAR, g.baby, g.rnd);   // 既是图词又是短句的（Good morning!）Quiz 只给一次
            paused = false;
            show(0, 0);
        }

        private void show(int i, int dir) {
            idx = i;
            slideT = 0; slideDir = dir; holdT = 0; showT = 0; enBounce = 9;
            progStr = (i + 1) + " / " + qs.size();
            String id = qs.get(i).target.id;
            paths[0] = "en/" + id; paths[1] = "zh/" + id; paths[2] = paths[0];
            phrasePic = picFor(g.unit, qs.get(i).target);
            pendingSay = true;   // 滑进来 0.4 秒后再读
        }

        private void sayItem() { pendingSay = false; holdT = 0; g.speak(paths[0], paths[1], paths[2]); }

        @Override
        void resume() { if (!paused) sayItem(); }

        @Override
        void stop() { pendingSay = false; }

        @Override
        boolean key(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int d = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (g.speech != null) g.speech.stop();
                paused = false;   // 翻页就接着自动放（会读新的一张），暂停胶囊也收起来
                int ni = idx + d;
                if (ni >= qs.size()) { g.finishEar(); return true; }
                if (ni < 0) { enBounce = 0; g.sound(Sfx.POP); show(0, 0); slideT = 1; return true; }
                g.sound(Sfx.MOVE);
                show(ni, d);
                return true;
            }
            if (GameView.isOk(k)) {
                paused = !paused;
                g.sound(Sfx.CLICK);
                if (paused) { pendingSay = false; if (g.speech != null) g.speech.stop(); }
                else sayItem();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) { sayItem(); return true; }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        @Override
        void update(float dt) {
            slideT = Math.min(1, slideT + dt / 0.4f);
            showT += dt; enBounce += dt;
            if (pendingSay && showT >= 0.4f) sayItem();
            String cur = g.speech != null ? g.speech.current() : null;
            if (cur != lastCur) {
                if (cur != null && cur.startsWith("en/")) enBounce = 0;
                lastCur = cur;
            }
            // 读完（busy 变 false）才开始数停顿，不靠固定时长
            if (!paused && !pendingSay && !g.speaking()) {
                holdT += dt;
                if (holdT >= g.earGap()) {
                    if (idx + 1 < qs.size()) show(idx + 1, 1);
                    else g.finishEar();
                }
            }
        }

        /** 自己画的对话气泡（三个点），k 是大小倍数，(x, y) 是气泡中心。 */
        private void drawBubble(Canvas c, float x, float y, float k) {
            Ui ui = g.ui;
            float s = g.s;
            ui.path.reset();
            ui.path.moveTo(ui.X(x - 50 * k), ui.Y(y + 40 * k));
            ui.path.lineTo(ui.X(x - 70 * k), ui.Y(y + 85 * k));
            ui.path.lineTo(ui.X(x - 10 * k), ui.Y(y + 40 * k));
            ui.path.close();
            ui.stroke.setStrokeWidth(7 * s);
            ui.stroke.setColor(Ui.INK);
            c.drawPath(ui.path, ui.stroke);
            ui.panel(c, x - 100 * k, y - 60 * k, x + 100 * k, y + 50 * k, 40 * k, 0xFF4FC3F7);
            ui.p.setColor(0xFF4FC3F7);
            c.drawPath(ui.path, ui.p);
            ui.p.setColor(Color.WHITE);
            for (int d = -1; d <= 1; d++) {
                float bob = (float) Math.sin(g.time * 5 + d) * 4 * k;
                c.drawCircle(ui.X(x + d * 50 * k), ui.Y(y - 5 * k + bob), 15 * k * s, ui.p);
            }
        }

        @Override
        void draw(Canvas c) {
            Ui ui = g.ui;
            float s = g.s;
            ui.pill(c, 1600 - 40 - 250, 22, 250, "🎧", progStr, GameView.ACCENT, 0);
            Item t = qs.get(idx).target;
            float e = Ui.outCubic(slideT);
            float dx = (1 - e) * 260 * slideDir;
            float k = 0.85f + 0.15f * Ui.outBack(slideT);
            String cur = lastCur;
            boolean enOn = cur != null && cur.startsWith("en/"), zhOn = cur != null && cur.startsWith("zh/");
            c.save();
            c.translate(dx * s, 0);
            c.scale(k, k, ui.X(800), ui.Y(450));
            // 图（没有图的短句画一个大对话气泡）；读英文时弹一下
            float sq = GameView.squash(enBounce);
            float py = 320, ps = 400;
            c.save();
            c.scale(1 + sq, 1 - sq, ui.X(800), ui.Y(py + ps / 2));
            ui.panel(c, 800 - ps / 2, py - ps / 2, 800 + ps / 2, py + ps / 2, 44, Color.WHITE);
            if (phrasePic != null) Pics.draw(c, phrasePic, ui.X(800), ui.Y(py), (ps - 50) * s);
            if (!t.pic) drawBubble(c, phrasePic == null ? 800 : 800 - ps / 2 + 20, phrasePic == null ? py : py - ps / 2 + 10, phrasePic == null ? 1.6f : 0.6f);
            c.restore();
            String en = t.en;
            float fs = g.fit(en, 104, 1400);
            float ek = enOn ? 1.06f : 1;
            c.save();
            c.scale(ek, ek, ui.X(800), ui.Y(630));
            ui.label(c, en, 800, 630 + fs * 0.35f, fs, enOn ? 0xFFFF7043 : GameView.ACCENT_DARK, Color.WHITE, Paint.Align.CENTER);
            c.restore();
            String zh = t.zh;
            float zs = g.fit(zh, 66, 1300);
            ui.label(c, zh, 800, 745 + zs * 0.35f, zs, zhOn ? 0xFFFF7043 : GameView.SOFT, Color.WHITE, Paint.Align.CENTER);
            c.restore();
            // 底部：暂停 / 操作提示
            if (paused) {
                float pk = 1 + 0.04f * (float) Math.sin(g.time * 4);
                c.save();
                c.scale(pk, pk, ui.X(800), ui.Y(850));
                ui.panel(c, 800 - 170, 818, 800 + 170, 882, 32, 0xFF66BB6A);
                ui.label(c, "OK ▶ 继续", 800, 863, 36, Color.WHITE, 0, Paint.Align.CENTER);
                c.restore();
            } else {
                ui.label(c, "◀ ▶ 翻页　OK 暂停　▲ 再听", 800, 868, 32, GameView.SOFT, Color.WHITE, Paint.Align.CENTER);
            }
        }
    }

    /**
     * 拼单词：上面是图（进题先读单词），中间一排空格，下面一排字母块（单词的字母打乱 + 2 个干扰字母）。
     * ◀▶ 选字母块（用过的藏起来、光标跳过），OK 放进下一个空格：对了字母块飞进去（easeOutCubic），错了晃一下留在原地。
     * 同一个字母出现两次（doll、apple）时哪块都算对。拼完读整词、冒星星、图挤压回弹，再进下一题。▲ 再听。
     * 宝宝模式第一个字母已经填好。一题里按错过一次就不算“第一次就答对”。字母一律小写（和课本一样）。
     */
    static final class SpellPlay extends Play {
        private static final String[] ABC = new String[26];
        static { for (int i = 0; i < 26; i++) ABC[i] = String.valueOf((char) ('a' + i)); }
        private static final float FLY = 0.35f, SLOT_Y = 520, TILE_Y = 735, CELL = 118, CELL_H = 132;

        private List<Question> qs = new ArrayList<Question>();
        private Question q;
        private int qi, firstRight, n, filled, sel;
        private String word = "", path = "";
        private char[] letters = new char[0];
        private boolean[] used = new boolean[0];
        private int[] slotTile = new int[0];
        private float[] flyT = new float[0], shakeT = new float[0], focus = new float[0];
        private final boolean[] gold = new boolean[Quiz.ROUND + 4];
        private boolean firstTry, done, pendingSay, celebrated;
        private float qT, doneT, pokeT = 9;
        private final float[] pt = new float[2];

        SpellPlay(GameView g) { super(g); }

        @Override
        void start() {
            qs = Quiz.round(g.unit, Quiz.SPELL, g.baby, g.rnd);
            qi = 0; firstRight = 0;
            for (int i = 0; i < gold.length; i++) gold[i] = false;
            show(0);
        }

        private void show(int i) {
            qi = i;
            q = qs.get(i);
            word = q.target.en.toLowerCase();
            n = word.length();
            letters = q.letters;
            int m = letters.length;
            used = new boolean[m];
            flyT = new float[m]; shakeT = new float[m]; focus = new float[m];
            for (int k = 0; k < m; k++) { flyT[k] = 9; shakeT[k] = 9; }
            slotTile = new int[n];
            for (int k = 0; k < n; k++) slotTile[k] = -1;
            filled = 0;
            // 宝宝模式：首字母已经放好（随便拿一块同样字母的）
            for (int k = 0; k < q.prefilled && k < n; k++) {
                int t = findTile(word.charAt(k));
                if (t >= 0) { used[t] = true; slotTile[k] = t; filled++; }
            }
            sel = nextFree(-1, 1);
            firstTry = true; done = false; celebrated = false;
            qT = 0; doneT = 0; pokeT = 9;
            path = "en/" + q.target.id;
            pendingSay = true;   // 图弹出来后读单词
            android.util.Log.d("EnglishActivity", "spell " + (i + 1) + " word=" + word + " letters=" + new String(letters) + " prefilled=" + filled);
        }

        private int findTile(char ch) {
            for (int k = 0; k < letters.length; k++) if (!used[k] && letters[k] == ch) return k;
            return -1;
        }

        /** 从 from 往 d 方向找下一个还没用的字母块（绕回），没有返回 -1。 */
        private int nextFree(int from, int d) {
            int m = letters.length;
            for (int step = 1; step <= m; step++) {
                int k = ((from + d * step) % m + m) % m;
                if (!used[k]) return k;
            }
            return -1;
        }

        @Override
        void resume() { if (!done) g.speak(path); }

        @Override
        void stop() { pendingSay = false; }

        @Override
        boolean key(int k) {
            boolean lr = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if ((lr || GameView.isOk(k)) && qT < 0.5f) return true;   // 字母块还没弹出来
            if (lr) {
                if (done) return true;
                int d = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                int ns = nextFree(sel < 0 ? (d > 0 ? -1 : 0) : sel, d);
                if (ns >= 0) { sel = ns; g.sound(Sfx.MOVE); }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                if (!done) { pendingSay = false; g.speak(path); }
                return true;
            }
            if (GameView.isOk(k)) {
                if (done || sel < 0) return true;
                place(sel);
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void place(int i) {
            if (letters[i] == word.charAt(filled)) {
                used[i] = true; flyT[i] = 0;
                slotTile[filled] = i;
                filled++;
                g.sound(Sfx.POP);
                if (filled >= n) { done = true; doneT = 0; }
                else sel = nextFree(i, 1);
            } else {
                shakeT[i] = 0;
                firstTry = false;
                g.sound(Sfx.MISS);
            }
        }

        @Override
        void update(float dt) {
            qT += dt; pokeT += dt;
            for (int k = 0; k < letters.length; k++) {
                flyT[k] += dt; shakeT[k] += dt;
                focus[k] = Ui.approach(focus[k], k == sel && !used[k] && !done ? 1 : 0, 14, dt);
            }
            if (pendingSay && qT >= 0.45f) { pendingSay = false; g.speak(path); }
            if (done) {
                doneT += dt;
                if (!celebrated && doneT >= FLY) {   // 最后一块落进空格后再庆祝
                    celebrated = true;
                    if (firstTry) { firstRight++; gold[qi] = true; }
                    g.sound(Sfx.GOLD);
                    pokeT = 0;
                    g.ui.fx.burst(800, 250, 0xFFFFCA28, 14);
                    for (int s = 0; s < n; s++) { slotCenter(s); g.ui.fx.burst(pt[0], pt[1], 0xFFFFCA28, 3); }
                    g.speak(path);
                }
                if (celebrated && doneT >= FLY + Math.max(1.0f, g.advanceDelay()) && !g.speaking()) {
                    if (qi + 1 >= qs.size()) g.finishRound(firstRight, qs.size());
                    else show(qi + 1);
                }
            }
        }

        private float gap() { return n >= 7 ? 12 : 18; }

        private float[] slotCenter(int s) {
            float gp = gap();
            pt[0] = 800 + (s - (n - 1) / 2f) * (CELL + gp);
            pt[1] = SLOT_Y;
            return pt;
        }

        private float[] tileCenter(int k) {
            int m = letters.length;
            float gp = m >= 9 ? 18 : 26;
            pt[0] = 800 + (k - (m - 1) / 2f) * (CELL + gp);
            pt[1] = TILE_Y;
            return pt;
        }

        @Override
        void draw(Canvas c) {
            Ui ui = g.ui;
            float s = g.s;
            g.drawProgress(c, qs.size(), qi, gold, celebrated);
            // 上面：图（拼完挤压回弹）
            float bx = 800, by = 250, bs = 300;
            float k0 = Ui.outBack(qT / 0.4f);
            float sq = GameView.squash(pokeT);
            c.save();
            c.scale(k0 * (1 + sq), k0 * (1 - sq), ui.X(bx), ui.Y(by + bs / 2));
            ui.panel(c, bx - bs / 2, by - bs / 2, bx + bs / 2, by + bs / 2, 40, Color.WHITE);
            Pics.draw(c, q.target.id, ui.X(bx), ui.Y(by), (bs - 50) * s);
            c.restore();
            ui.label(c, "▲ 再听", bx + bs / 2 + 30, by + 14, 36, GameView.SOFT, Color.WHITE, Paint.Align.LEFT);
            // 中间：空格
            for (int sl = 0; sl < n; sl++) {
                float[] p = slotCenter(sl);
                float x = p[0], y = p[1];
                float pop = Ui.outBack((qT - 0.1f - 0.04f * sl) / 0.35f);
                if (pop <= 0.01f) continue;
                c.save();
                c.scale(pop, pop, ui.X(x), ui.Y(y));
                boolean next = sl == filled && !done;
                ui.p.setColor(next ? 0x99FFFFFF : 0x66FFFFFF);
                ui.rf.set(ui.X(x - CELL / 2), ui.Y(y - CELL_H / 2), ui.X(x + CELL / 2), ui.Y(y + CELL_H / 2));
                c.drawRoundRect(ui.rf, 24 * s, 24 * s, ui.p);
                // 下划线；下一个要填的空格一闪一闪
                float ul = next ? 0.6f + 0.4f * (float) Math.sin(g.time * 6) : 0.35f;
                ui.p.setColor(Color.argb((int) (255 * ul), 92, 107, 192));
                ui.rf.set(ui.X(x - CELL / 2 + 12), ui.Y(y + CELL_H / 2 - 16), ui.X(x + CELL / 2 - 12), ui.Y(y + CELL_H / 2 - 6));
                c.drawRoundRect(ui.rf, 5 * s, 5 * s, ui.p);
                c.restore();
                int t = slotTile[sl];
                if (t >= 0 && flyT[t] >= FLY) {
                    float bounce = celebrated ? GameView.squash(doneT - FLY - 0.06f * sl) : 0;
                    drawTile(c, x, y, letters[t], done && celebrated ? 0xFF66BB6A : 0xFF42A5F5, 1, bounce, 0);
                }
            }
            // 下面：字母块
            for (int t = 0; t < letters.length; t++) {
                float pop = Ui.outBack((qT - 0.15f - 0.035f * t) / 0.35f);
                if (pop <= 0.01f) continue;
                if (used[t]) {
                    if (flyT[t] < FLY) {   // 飞向空格
                        int sl = -1;
                        for (int x = 0; x < n; x++) if (slotTile[x] == t) sl = x;
                        if (sl < 0) continue;
                        float[] a = tileCenter(t);
                        float ax = a[0], ay = a[1];
                        float[] b = slotCenter(sl);
                        float e = Ui.outCubic(flyT[t] / FLY);
                        drawTile(c, Ui.lerp(ax, b[0], e), Ui.lerp(ay, b[1], e) - 60 * (float) Math.sin(Math.PI * e), letters[t], 0xFF42A5F5, 1 + 0.12f * (1 - e), 0, 0);
                    }
                    continue;
                }
                float[] p = tileCenter(t);
                float f = focus[t];
                float x = p[0] + GameView.shake(shakeT[t]), y = p[1] - 14 * Ui.outCubic(f);
                if (f > 0.02f) {
                    ui.p.setColor(Color.argb((int) (150 * f), 255, 152, 0));
                    ui.rf.set(ui.X(x - CELL / 2 - 12), ui.Y(y - CELL_H / 2 - 12), ui.X(x + CELL / 2 + 12), ui.Y(y + CELL_H / 2 + 12));
                    c.drawRoundRect(ui.rf, 34 * s, 34 * s, ui.p);
                }
                int col = shakeT[t] < 0.9f ? 0xFFEF9A9A : f > 0.5f ? 0xFFFF9800 : 0xFF7986CB;
                float gone = done ? 1 - Ui.inCubic(doneT / 0.3f) : 1;   // 拼完了，剩下的干扰字母缩走
                if (gone <= 0.01f) continue;
                drawTile(c, x, y, letters[t], col, pop * gone * (1 + 0.08f * Ui.outBack(f)), 0, 0);
            }
            ui.label(c, "◀ ▶ 选字母　OK 放进去　▲ 再听", 800, 872, 32, GameView.SOFT, Color.WHITE, Paint.Align.CENTER);
        }

        private void drawTile(Canvas c, float x, float y, char ch, int col, float k, float sq, float rot) {
            Ui ui = g.ui;
            c.save();
            c.scale(k * (1 + sq), k * (1 - sq), ui.X(x), ui.Y(y + CELL_H / 2));
            ui.panel(c, x - CELL / 2, y - CELL_H / 2, x + CELL / 2, y + CELL_H / 2, 26, col);
            int li = ch - 'a';
            String str = li >= 0 && li < 26 ? ABC[li] : "?";
            ui.label(c, str, x, y + 30, 92, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            c.restore();
        }
    }

    /**
     * 小对话：上面一句中文情境（也读出来），中间一个小场景（Scenes），下面 2～3 句英文（宝宝模式 2 句）。
     * 进题读中文情境，再按显示顺序读每个选项，正在读的选项亮起来（Speech.current()）。▲ 整段再听。
     * ◀▶（或 ▼）选，OK 确定：对了场景播放动作、读这句话、冒星星；错了晃一下，读正确的那句。
     */
    static final class TalkPlay extends Play {
        private static final float SCENE_T = 165, SCENE_B = 560, OPT_Y = 585;
        private List<Question> qs = new ArrayList<Question>();
        private Question q;
        private int qi, sel, answered, firstRight, nOpt, speakingIdx = -1;
        private boolean firstTry, pendingSay;
        private final boolean[] gold = new boolean[Quiz.ROUND + 4];
        private final float[] focus = new float[4], shakeT = new float[4], lit = new float[4];
        private float qT, doneT;
        private String[] paths = new String[0];
        private String answerPath = "", action = "", prop = "-", zh = "";

        TalkPlay(GameView g) { super(g); }

        @Override
        void start() {
            qs = Quiz.round(g.unit, Quiz.TALK, g.baby, g.rnd);
            qi = 0; firstRight = 0;
            for (int i = 0; i < gold.length; i++) gold[i] = false;
            show(0);
        }

        private void show(int i) {
            qi = i;
            q = qs.get(i);
            nOpt = Math.min(4, q.options.length);
            sel = -1; answered = -1; firstTry = true; speakingIdx = -1;
            qT = 0; doneT = 0;
            for (int k = 0; k < 4; k++) { focus[k] = 0; shakeT[k] = 9; lit[k] = 0; }
            paths = new String[nOpt + 1];
            paths[0] = "zh/" + q.dialog.id;
            int ans = 0;
            for (int k = 0; k < nOpt; k++) { paths[k + 1] = "en/" + q.options[k].id; if (q.options[k] == q.target) ans = k; }
            answerPath = "en/" + q.target.id;
            action = q.dialog.action; prop = q.dialog.prop; zh = q.dialog.zh;
            Scenes.reset(action, prop);
            pendingSay = true;   // 选项弹出来后读
            android.util.Log.d("EnglishActivity", "talk " + (i + 1) + " dialog=" + q.dialog.id + " scene=" + action + ":" + prop + " answer=" + ans + " of " + nOpt);
        }

        private void sayAll() { pendingSay = false; g.speak(paths); }

        @Override
        void resume() { if (answered < 0) sayAll(); }

        @Override
        void stop() { pendingSay = false; }

        @Override
        boolean key(int k) {
            boolean move = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_DOWN;
            if ((move || GameView.isOk(k)) && qT < 0.55f) return true;   // 选项还没弹出来
            if (move) {
                if (answered >= 0) return true;
                int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                sel = sel < 0 ? (d > 0 ? 0 : nOpt - 1) : (sel + d + nOpt) % nOpt;
                g.sound(Sfx.MOVE);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                if (answered < 0) sayAll();
                return true;
            }
            if (GameView.isOk(k)) {
                if (answered >= 0) return true;
                if (sel < 0) sayAll(); else answer(sel);
                return true;
            }
            return false;
        }

        private void answer(int i) {
            pendingSay = false;
            if (q.options[i] == q.target) {
                answered = i; doneT = 0;
                if (firstTry) { firstRight++; gold[qi] = true; }
                g.sound(Sfx.GOLD);
                g.ui.fx.burst(800, optY(i), 0xFFFFCA28, 14);
                g.ui.fx.burst(800, SCENE_T + 120, 0xFFFFCA28, 10);
            } else {
                firstTry = false;
                shakeT[i] = 0;
                g.sound(Sfx.MISS);
            }
            g.speak(answerPath);
        }

        @Override
        void update(float dt) {
            qT += dt;
            Scenes.update(dt);
            String cur = g.speech != null ? g.speech.current() : null;
            speakingIdx = -1;
            if (cur != null) for (int k = 0; k < nOpt; k++) if (cur.equals(paths[k + 1])) speakingIdx = k;
            for (int k = 0; k < nOpt; k++) {
                focus[k] = Ui.approach(focus[k], k == sel || k == answered ? 1 : 0, 14, dt);
                lit[k] = Ui.approach(lit[k], k == speakingIdx ? 1 : 0, 12, dt);
                shakeT[k] += dt;
            }
            if (pendingSay && qT >= 0.6f) sayAll();
            if (answered >= 0) {
                doneT += dt;
                if (doneT >= Math.max(2.2f, g.advanceDelay()) && !g.speaking()) {
                    if (qi + 1 >= qs.size()) g.finishRound(firstRight, qs.size());
                    else show(qi + 1);
                }
            }
        }

        private float optH() { return nOpt <= 2 ? 104 : 84; }

        private float optY(int i) { return OPT_Y + optH() / 2 + i * (optH() + (nOpt <= 2 ? 26 : 14)); }

        @Override
        void draw(Canvas c) {
            Ui ui = g.ui;
            float s = g.s;
            g.drawProgress(c, qs.size(), qi, gold, answered >= 0);
            // 上面：中文情境（读中文时变橙色）
            boolean zhOn = speakingIdx < 0 && g.speech != null && paths.length > 0 && paths[0].equals(g.speech.current());
            float zs = g.fit(zh, 52, 980);
            ui.label(c, zh, 800, 128, zs, zhOn ? 0xFFFF7043 : GameView.ACCENT_DARK, Color.WHITE, Paint.Align.CENTER);
            // 中间：小场景
            float k0 = Ui.outBack(qT / 0.4f);
            float sw = 1000, sh = SCENE_B - SCENE_T, scy = (SCENE_T + SCENE_B) / 2;
            c.save();
            c.scale(k0, k0, ui.X(800), ui.Y(scy));
            ui.panel(c, 800 - sw / 2 - 8, SCENE_T - 8, 800 + sw / 2 + 8, SCENE_B + 8, 42, Color.WHITE);
            Scenes.draw(c, action, prop, answered >= 0 ? doneT : -1, ui.X(800), ui.Y(scy), sw * s, sh * s);
            c.restore();
            ui.label(c, "▲ 再听", 800 + sw / 2 + 28, SCENE_T + 40, 34, GameView.SOFT, Color.WHITE, Paint.Align.LEFT);
            // 下面：英文选项
            for (int i = 0; i < nOpt; i++) drawOption(c, i, optY(i));
        }

        private void drawOption(Canvas c, int i, float cy) {
            Ui ui = g.ui;
            float s = g.s;
            float pop = Ui.outBack((qT - 0.15f - 0.08f * i) / 0.35f);
            if (pop <= 0.01f) return;
            float bw = 1160, bh = optH(), cx = 800;
            float f = focus[i], l = lit[i];
            float k = pop * (1 + 0.04f * Ui.outBack(f) + 0.03f * l);
            float sq = i == answered ? GameView.squash(doneT) : 0;
            float dx = GameView.shake(shakeT[i]);
            c.save();
            c.translate(dx * s, 0);
            c.scale(k * (1 + sq * 0.5f), k * (1 - sq), ui.X(cx), ui.Y(cy + bh / 2));
            if (f > 0.02f) {
                ui.p.setColor(i == answered ? Color.argb((int) (170 * f), 129, 199, 132) : Color.argb((int) (150 * f), 255, 152, 0));
                ui.rf.set(ui.X(cx - bw / 2 - 12), ui.Y(cy - bh / 2 - 12), ui.X(cx + bw / 2 + 12), ui.Y(cy + bh / 2 + 12));
                c.drawRoundRect(ui.rf, (bh / 2 + 12) * s, (bh / 2 + 12) * s, ui.p);
            }
            int col = i == answered ? 0xFF66BB6A : shakeT[i] < 1.2f ? 0xFFEF9A9A : f > 0.5f ? 0xFFFF9800 : 0xFF7986CB;
            if (l > 0.02f && i != answered && shakeT[i] >= 1.2f && f <= 0.5f) col = blend(col, 0xFFFFB300, l);   // 正在读：变成金黄
            ui.panel(c, cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, bh / 2, col);
            // 正在读的那句：左边一个小喇叭
            if (l > 0.02f) {
                c.save();
                float ek = Ui.outBack(l);
                c.scale(ek, ek, ui.X(cx - bw / 2 + 58), ui.Y(cy));
                g.emoji(c, "🔊", cx - bw / 2 + 58, cy - 2, bh * 0.5f);
                c.restore();
            }
            String w = q.options[i].en;
            float fs = g.fit(w, bh * 0.6f, bw - 200);
            ui.label(c, w, cx, cy + fs * 0.36f, fs, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            c.restore();
        }

        private static int blend(int a, int b, float t) {
            return Color.rgb((int) Ui.lerp(Color.red(a), Color.red(b), t), (int) Ui.lerp(Color.green(a), Color.green(b), t), (int) Ui.lerp(Color.blue(a), Color.blue(b), t));
        }
    }
}
