package com.jack.tvten;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;

/**
 * 凑十和加减：小兔“糖糖”和一架跷跷板、一架小飞机。
 * - 凑 5 / 凑十：左边的盘子里放着 5（或 10）个苹果，右边已经有 n 个，按 OK 一个一个往右边放苹果，
 *   放到跷跷板平了就成功；放多了跷跷板往右沉，◀ 拿走一个。
 * - 加法：右边盘子里是 a + b 个苹果（两种颜色），选一块写着数字的砝码放到左边，平了就对。
 *   不平的话跷跷板会告诉你是轻了还是重了。
 * - 减法（飞机载乘客）：飞机里坐着 n 位小客人，按 OK 让 k 位撑小伞跳伞，再选“还剩几位”。
 * 答错不扣分：砝码弹回去、选项变灰；连续答错两次，正确的砝码会亮起来。
 * 宝宝模式：凑 5、凑十（5 以上起步）、5 以内加法，3 个选项。
 */
public class TenActivity extends Activity {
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

    static class GameView extends LearnBase {
        // 阶段
        private static final int BUILD = 0, PICK = 1, DROP = 2, OUT = 3, ASK = 4, RIGHT = 5;
        private static final float PIVOT_X = 800, PIVOT_Y = 370, HALF = 360;
        private static final int[] BUB = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int[] SKIN = {0xFFFFB74D, 0xFFA1887F, 0xFFF5F5F5, 0xFFFFE082, 0xFFB0BEC5};
        private static final String[] ICONS = {"5", "10", "3+4", "9−4", "8+6", "15−7", "±"};
        private static final String[] NAMES = {"凑 5", "凑十", "10 以内加", "10 以内减", "20 以内加", "20 以内减", "加减混合"};
        private static final String[] B_ICONS = {"5", "10", "2+1"};
        private static final String[] B_NAMES = {"凑 5", "凑十", "5 以内加"};

        private final Critter bunny = Critter.bunny();   // 小兔“糖糖”
        private TenData.Q q = new TenData.Q();
        private final int[] used = new int[16];
        private int usedN, lastKey = -1;

        private int phase, nOpt, sel, added, over, dropped, goneN, ansIdx, wrongSide;
        private boolean overNoted;
        private final int[] optV = new int[4];
        private final boolean[] dis = new boolean[4];
        private final float[] shake = new float[4];
        private float qT, phaseT, selShown, happyT = 9, oopsT = 9, dropT, outAt, beam, beamV;
        private String eqLine = "";
        // 右盘苹果出生的时间（掉下来的弹跳），SEE 和 ADD 用
        private final float[] born = new float[24];
        // 飞机乘客
        private final float[] goneT = new float[20];
        private final boolean[] gone = new boolean[20];

        GameView(Context context) {
            super(context, "ten");
            setup("凑十和加减", ICONS, NAMES, B_ICONS, B_NAMES, false, 8, 6);
            levelCol = 0xFFFF7043; accent = 0xFFFFB74D; titleCol = 0xFFF4511E;
            hudLevelIcon = "⚖"; hudLevelWord = "第 ";
            skyTop = Color.rgb(224, 247, 250); skyBottom = Color.rgb(255, 249, 196);
            bunny.lookFront = true;
            bunny.face = -1;
        }

        // ------------------------------------------------------------ 出题

        @Override
        void newRound() { usedN = 0; lastKey = -1; bunny.pose = Toon.IDLE; }

        @Override
        void newQuestion() {
            int guard = 0;
            boolean dup;
            do {   // 先尽量不重复本轮出过的题；题太少（凑 5 只有 4 种）时，退而求其次，只保证不连着出同一题
                q = TenData.make(random, level, baby);
                int k = q.key();
                dup = k == lastKey;
                if (guard < 60) for (int i = 0; i < usedN; i++) if (used[i] == k) dup = true;
            } while (dup && ++guard < 200);
            lastKey = q.key();
            if (usedN < used.length) used[usedN++] = lastKey;
            nOpt = baby ? 3 : 4;
            qT = 0; phaseT = 0; added = 0; over = 0; dropped = 0; goneN = 0; overNoted = false;
            dropT = 0; wrongSide = 0;
            for (int i = 0; i < 20; i++) gone[i] = false;
            for (int i = 0; i < born.length; i++) born[i] = 0.05f + 0.1f * i;
            if (q.type == TenData.SEE) {
                phase = BUILD;
                eqLine = q.a + " + ?  = " + q.target;
                say(qIndex == 0 ? "OK 放一个苹果" : "放到平平的", 2.4f);
            } else if (q.type == TenData.ADD) {
                phase = PICK;
                eqLine = q.a + " + " + q.b + " = ?";
                makeOptions(level == 2 || baby ? 10 : 20);
                say(qIndex == 0 ? "选一块砝码" : "哪块能平？", 2.4f);
            } else {
                phase = OUT;
                eqLine = q.a + " − " + q.b + " = ?";
                makeOptions(q.a);
                say(qIndex == 0 ? "OK 让客人跳伞" : "跳伞 " + q.b + " 位", 2.4f);
            }
            beam = restAngle(); beamV = 0;
        }

        private void makeOptions(int hi) {
            int[] v = TenData.options(random, q.ans, nOpt, hi);
            for (int i = 0; i < nOpt; i++) {
                optV[i] = v[i]; dis[i] = false; shake[i] = 9;
                if (v[i] == q.ans) ansIdx = i;
            }
            sel = nOpt / 2; selShown = sel;
        }

        private float optX(int i) { return 800 + (i - (nOpt - 1) / 2f) * 250; }

        // ------------------------------------------------------------ 输入

        @Override
        boolean gameKey(int k) {
            if (phase == BUILD) {
                int cap = q.target + 3 - q.a;
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP) {
                    if (added < cap) {
                        born[q.a + added] = qT;
                        added++;
                        sound(Sfx.POP);
                        bunny.poke();
                        if (q.a + added == q.target) { phase = RIGHT; phaseT = 0; balancedCheer(); }
                        else if (q.a + added > q.target) {
                            over++;
                            if (!overNoted) { overNoted = true; oops(); }   // 一道题最多记一次
                            say("重啦，◀ 拿走一个", 2.2f);
                            oopsT = 0;
                        } else if (sfx != null && soundOn) sfx.count(added);
                    }
                } else if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (added > 0) {
                        added--;
                        sound(Sfx.MOVE);
                        if (q.a + added == q.target) { phase = RIGHT; phaseT = 0; balancedCheer(); }
                    }
                }
                return true;
            }
            if (phase == OUT) {
                if (isOk(k) && goneN < q.b) {
                    int idx = q.a - 1 - goneN;
                    gone[idx] = true; goneT[idx] = qT;
                    goneN++;
                    sound(Sfx.WHOOSH);
                    if (sfx != null && soundOn) sfx.count(goneN);
                    outAt = qT;
                    bunny.poke();
                }
                return true;
            }
            if (phase == PICK || phase == ASK) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { moveSel(-1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { moveSel(1); return true; }
                if (isOk(k)) { if (!dis[sel]) choose(sel); return true; }
                if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) {
                    int dg = k - KeyEvent.KEYCODE_0;
                    for (int i = 0; i < nOpt; i++) if (optV[i] == dg && !dis[i]) { sel = i; choose(i); return true; }
                }
            }
            return true;
        }

        private void fillEq() {
            if (q.type == TenData.SEE) eqLine = q.a + " + " + q.ans + " = " + q.target;
            else if (q.type == TenData.ADD) eqLine = q.a + " + " + q.b + " = " + q.ans;
            else eqLine = q.a + " − " + q.b + " = " + q.ans;
        }

        private void balancedCheer() {
            fillEq();
            cheer(PIVOT_X, 360, Color.rgb(255, 235, 59));
            happyT = 0;
            bunny.jump(1);
            say("平啦！" + (q.type == TenData.SEE ? q.a + " + " + q.ans + " = " + q.target : ""), 2f);
        }

        private void moveSel(int d) {
            int n = sel + d;
            while (n >= 0 && n < nOpt && dis[n]) n += d;
            if (n >= 0 && n < nOpt) { sel = n; sound(Sfx.MOVE); }
        }

        private void choose(int i) {
            if (phase == PICK) {   // 把砝码放到左盘
                phase = DROP; phaseT = 0; dropT = 0; sound(Sfx.WHOOSH);
                return;
            }
            // ASK：飞机题直接判分
            if (optV[i] == q.ans) {
                phase = RIGHT; phaseT = 0; fillEq();
                cheer(optX(i), 800, Color.rgb(255, 235, 59));
                say(q.a + " − " + q.b + " = " + q.ans, 2f);
                happyT = 0; bunny.jump(1);
            } else {
                oops();
                dis[i] = true; shake[i] = 0; oopsT = 0; bunny.poke();
                say(wrongNow >= 2 ? "看这个亮亮的！" : "数一数还剩几位～", 1.8f);
                if (dis[sel]) moveSel(1);
                if (dis[sel]) moveSel(-1);
            }
        }

        // ------------------------------------------------------------ 更新

        private float leftWeight() {
            if (q.type == TenData.SEE) return q.target;
            if (q.type == TenData.ADD) return phase == DROP && dropT > 0.45f ? optV[sel] : 0;
            return 0;
        }

        private float rightWeight() {
            if (q.type == TenData.SEE) return q.a + added;
            return q.a + q.b;
        }

        private float restAngle() {
            float d = rightWeight() - leftWeight();
            return Math.max(-0.3f, Math.min(0.3f, d * 0.06f));
        }

        @Override
        void updateGame(float dt) {
            qT += dt; phaseT += dt; happyT += dt; oopsT += dt;
            for (int i = 0; i < nOpt; i++) shake[i] += dt;
            selShown = approach(selShown, sel, 16, dt);
            if (q.type != TenData.SUB) {
                // 跷跷板：弹簧 + 阻尼，沉下去会晃两下
                float target = phase == RIGHT ? 0 : restAngle();
                beamV += ((target - beam) * 55 - beamV * 7) * dt;
                beam += beamV * dt;
            }
            if (phase == DROP) {
                dropT += dt / 0.6f;
                if (dropT >= 1.5f) {   // 称完了
                    if (optV[sel] == q.ans) {
                        phase = RIGHT; phaseT = 0; balancedCheer();
                    } else {
                        oops();
                        dis[sel] = true; shake[sel] = 0; oopsT = 0;
                        wrongSide = optV[sel] < q.ans ? -1 : 1;
                        phase = PICK; phaseT = 0;
                        say(wrongSide < 0 ? "轻了，再选一块" : "重了，再选一块", 2f);
                        if (wrongNow >= 2) say("看这个亮亮的！", 2f);
                        if (dis[sel]) moveSel(1);
                        if (dis[sel]) moveSel(-1);
                        dropT = 0;
                    }
                }
            }
            if (phase == OUT && goneN == q.b && qT - outAt > 1.3f) {
                phase = ASK; phaseT = 0; say("还剩几位？", 2f);
            }
            if (phase == RIGHT && phaseT > 2.3f) nextQuestion();
            bunny.pose = happyT < 1.3f ? Toon.HAPPY : oopsT < 1.2f ? Toon.SAD : Toon.IDLE;
            bunny.update(dt);
        }

        // ------------------------------------------------------------ 画面

        @Override
        void drawBackground(Canvas c) {
            ui.sky(c, skyTop, skyBottom);
            paint.setColor(Color.argb(90, 255, 213, 79));
            c.drawCircle(X(1480), Y(150), (70 + 6 * (float) Math.sin(time * 1.4)) * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(1480), Y(150), 52 * s, paint);
            ui.cloud(c, (300 + time * 14) % 1900 - 150, 140, 200, 220);
            ui.cloud(c, (1200 + time * 9) % 1900 - 150, 250, 150, 170);
            meadow(c, 770);
        }

        @Override
        void drawGame(Canvas c) {
            ui.center(c, eqLine, 800, 205, 84, 0xFFE65100);
            if (q.type == TenData.SUB) drawPlane(c); else drawSeesaw(c);
            drawOptions(c);
            float x = 1480, feet = 800;
            bunny.draw(c, X(x), Y(feet), 250 * s);
            drawBubble(c, x - 10, feet - 275);
        }

        // ---------- 跷跷板

        private void drawSeesaw(Canvas c) {
            // 支架
            path.reset();
            path.moveTo(X(PIVOT_X), Y(PIVOT_Y));
            path.lineTo(X(PIVOT_X - 80), Y(775));
            path.lineTo(X(PIVOT_X + 80), Y(775));
            path.close();
            ui.stroke.setStrokeWidth(8 * s);
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawPath(path, paint);
            float ca = (float) Math.cos(beam), sa = (float) Math.sin(beam);
            float lx = PIVOT_X - HALF * ca, ly = PIVOT_Y - HALF * sa;
            float rx = PIVOT_X + HALF * ca, ry = PIVOT_Y + HALF * sa;
            // 盘子和苹果（盘子永远是平的）
            drawPan(c, lx, ly + 190, true);
            drawPan(c, rx, ry + 190, false);
            // 木板
            c.save();
            c.rotate((float) Math.toDegrees(beam), X(PIVOT_X), Y(PIVOT_Y));
            ui.panel(c, PIVOT_X - HALF - 30, PIVOT_Y - 20, PIVOT_X + HALF + 30, PIVOT_Y + 20, 20, 0xFFFFB74D);
            c.restore();
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(PIVOT_X), Y(PIVOT_Y), 22 * s, paint);
            paint.setColor(0xFFFFF3E0);
            c.drawCircle(X(PIVOT_X), Y(PIVOT_Y), 14 * s, paint);
            // 吊绳画在最上层的盘子前面不好看，所以放在木板之后、苹果之前已经足够；这里补两根细线
            strings(c, lx, ly, lx, ly + 190);
            strings(c, rx, ry, rx, ry + 190);
            if (phase == DROP || phase == PICK) drawLeftWeight(c, lx, ly + 190);
        }

        private void strings(Canvas c, float x0, float y0, float px, float py) {
            ui.stroke.setStrokeWidth(5 * s);
            ui.stroke.setColor(0xFF8D6E63);
            c.drawLine(X(x0), Y(y0), X(px - 150), Y(py), ui.stroke);
            c.drawLine(X(x0), Y(y0), X(px + 150), Y(py), ui.stroke);
        }

        /** 一个盘子：盘面 + 上面堆着的苹果。left 为 true 画左盘。 */
        private void drawPan(Canvas c, float px, float py, boolean left) {
            int total = left ? (q.type == TenData.SEE ? q.target : 0) : (int) rightWeight();
            int perRow = total > 10 ? 7 : 5;
            float r = total > 10 ? 20 : 26, step = r * 2 + 4;
            ui.panel(c, px - 170, py - 6, px + 170, py + 22, 14, 0xFFFFF3E0);
            for (int i = 0; i < total; i++) {
                int row = i / perRow, col = i % perRow;
                float x = px + (col - (Math.min(perRow, total) - 1) / 2f) * step;
                float y = py - 6 - r - row * (step - 2);
                int color = 0xFFE53935;
                float k = 1;
                if (!left) {
                    boolean extra = i >= q.a;   // 第二组 / 新放的
                    if (extra) color = q.type == TenData.SEE ? 0xFFFFB300 : 0xFF7CB342;
                    float t = (qT - born[Math.min(i, born.length - 1)]) / 0.6f;
                    if (q.type == TenData.SEE) {
                        if (t < 0) continue;
                        y -= (1 - Ui.outBounce(t)) * 260;
                    } else {
                        float tt = (qT - 0.1f - i * 0.04f) / 0.5f;
                        if (tt < 0) continue;
                        y -= (1 - Ui.outBounce(tt)) * 260;
                    }
                    if (phase == RIGHT) k = 1 + 0.1f * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.03f) / 0.4f));
                } else {
                    float tt = (qT - 0.05f - i * 0.04f) / 0.5f;
                    if (tt < 0) continue;
                    y -= (1 - Ui.outBounce(tt)) * 260;
                    if (phase == RIGHT) k = 1 + 0.1f * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.03f) / 0.4f));
                }
                apple(c, x, y, r * k, color);
            }
            // 提示：连续放多了两次，还差的位置画虚线圈
            if (!left && q.type == TenData.SEE && over >= 2 && phase == BUILD && total < q.target) {
                int tt = q.target;
                for (int i = total; i < tt; i++) {
                    int row = i / perRow, col = i % perRow;
                    float x = px + (col - (Math.min(perRow, tt) - 1) / 2f) * step;
                    float y = py - 6 - r - row * (step - 2);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5 * s);
                    paint.setColor(Color.argb((int) (140 + 90 * Math.sin(time * 6)), 255, 152, 0));
                    c.drawCircle(X(x), Y(y), r * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            // 数字牌
            String tag = left ? (q.type == TenData.SEE ? String.valueOf(q.target) : "") : String.valueOf(total);
            if (tag.length() > 0) ui.label(c, tag, px, py + 70, 46, Color.WHITE, Toon.dark(0xFFFF7043, 0.5f), Paint.Align.CENTER);
        }

        /** 左盘里的砝码：选的那块先悬在盘子上方，OK 后掉下来。 */
        private void drawLeftWeight(Canvas c, float px, float py) {
            if (q.type != TenData.ADD) return;
            if (phase == PICK) {
                float bob = (float) Math.sin(time * 4) * 8;
                weight(c, px, py - 230 + bob, 0.85f, 0, 150, BUB[sel % 4], String.valueOf(optV[sel]), false, false);
                ui.center(c, "OK 放上去", px, py - 330, 34, 0xFF6D5A63);
            } else if (phase == DROP) {
                float t = clamp01(dropT / 0.6f);
                float y = py - 54 - (1 - Ui.outBounce(t)) * 260;
                int al = 255;
                if (dropT > 1.2f) { al = (int) (255 * (1 - clamp01((dropT - 1.2f) / 0.3f))); }
                weight(c, px, y, 0.85f, 0, al, BUB[sel % 4], String.valueOf(optV[sel]), false, false);
                if (dropT > 0.7f) {
                    float k = easeOutBack((dropT - 0.7f) / 0.4f);
                    String tip = optV[sel] == q.ans ? "刚刚好" : optV[sel] < q.ans ? "轻了" : "重了";
                    ui.title(c, tip, px, py - 330, 52 * Math.max(0.01f, k) , optV[sel] == q.ans ? 0xFF2E7D32 : 0xFFEF6C00);
                }
            }
        }

        /** 一块砝码：深色描边、上亮下暗、高光、顶上一个提环。 */
        private void weight(Canvas c, float x, float y, float k, float rot, int al, int color, String label, boolean focus, boolean glow) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(k * s, k * s);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (al * (0.4f + 0.3f * g)), 255, 241, 118));
                rect.set(-100, -80, 100, 80);
                c.drawRoundRect(rect, 40, 40, paint);
            }
            ui.stroke.setStrokeWidth(10);
            ui.stroke.setColor((Toon.OUTLINE & 0x00FFFFFF) | (al << 24));
            ui.stroke.setStyle(Paint.Style.STROKE);
            c.drawCircle(0, -66, 20, ui.stroke);
            path.reset();
            path.moveTo(-76, 56); path.lineTo(76, 56); path.lineTo(52, -40); path.lineTo(-52, -40); path.close();
            ui.stroke.setStrokeWidth(12);
            c.drawPath(path, ui.stroke);
            paint.setColor((Toon.dark(color, 0.8f) & 0x00FFFFFF) | (al << 24));
            c.drawPath(path, paint);
            paint.setColor((color & 0x00FFFFFF) | (al << 24));
            path.reset();
            path.moveTo(-70, 44); path.lineTo(70, 44); path.lineTo(49, -38); path.lineTo(-49, -38); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb((int) (al * 0.45f), 255, 255, 255));
            rect.set(-36, -30, -14, 20);
            c.drawRoundRect(rect, 10, 10, paint);
            if (focus) {
                ui.stroke.setStrokeWidth(8);
                ui.stroke.setColor(Color.argb((int) (al * (0.75f + 0.25f * Math.sin(time * 6))), 255, 255, 255));
                c.drawPath(path, ui.stroke);
            }
            ui.stroke.setStyle(Paint.Style.STROKE);
            text.setTextSize(label.length() > 1 ? 58 : 68);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.argb(al, 255, 255, 255));
            Emo.text(c, label, 0, 22, text);
            c.restore();
        }

        // ---------- 飞机

        private void drawPlane(Canvas c) {
            int n = q.a;
            int rows = n > 10 ? 2 : 1;
            float bob = (float) Math.sin(time * 1.8) * 7;
            float cy = 450 + bob, hh = rows == 2 ? 240 : 170;
            float l = 270, r = 1280;
            // 尾翼、机翼
            path.reset();
            path.moveTo(X(l + 40), Y(cy - hh / 2 + 10)); path.lineTo(X(l - 30), Y(cy - hh / 2 - 120)); path.lineTo(X(l + 130), Y(cy - hh / 2 + 4)); path.close();
            ui.stroke.setStrokeWidth(8 * s); ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(0xFFEF5350);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(X(640), Y(cy + hh / 2 - 20)); path.lineTo(X(560), Y(cy + hh / 2 + 130)); path.lineTo(X(760), Y(cy + hh / 2 + 130)); path.lineTo(X(930), Y(cy + hh / 2 - 20)); path.close();
            c.drawPath(path, ui.stroke);
            paint.setColor(0xFFEF5350);
            c.drawPath(path, paint);
            // 机身
            ui.panel(c, l, cy - hh / 2, r, cy + hh / 2, hh / 2, 0xFFFFFFFF);
            paint.setColor(0xFF64B5F6);
            rect.set(X(l + 70), Y(cy + hh / 2 - 38), X(r - 40), Y(cy + hh / 2 - 18));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            // 窗户和客人
            float gap = 88;
            for (int i = 0; i < n; i++) {
                int row = i / 10, col = i % 10;
                int inRow = Math.min(10, n - row * 10);
                float wx = 790 + (col - (inRow - 1) / 2f) * gap - 20;
                float wy = cy + (rows == 2 ? (row == 0 ? -52 : 52) : -10);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(wx), Y(wy), 40 * s, paint);
                paint.setColor(0xFF90CAF9);
                c.drawCircle(X(wx), Y(wy), 36 * s, paint);
                if (!gone[i]) {
                    float in = easeOutBack((qT - 0.05f - i * 0.03f) / 0.3f);
                    if (in > 0.01f) face(c, wx, wy + 4, 31 * in, i);
                }
            }
            // 跳伞的客人
            for (int i = 0; i < n; i++) {
                if (!gone[i]) continue;
                float t = (qT - goneT[i]) / 2.6f;
                if (t > 1) continue;
                int row = i / 10, col = i % 10;
                int inRow = Math.min(10, n - row * 10);
                float wx = 790 + (col - (inRow - 1) / 2f) * gap - 20;
                float wy = cy + (rows == 2 ? (row == 0 ? -52 : 52) : -10);
                float rise = easeOutCubic(t / 0.22f) * 150;
                float fall = clamp01((t - 0.22f) / 0.78f);
                float px = wx + (float) Math.sin(t * 7 + i) * 40 * clamp01(t * 4) + (wx < 790 ? -1 : 1) * fall * 90;
                float py = wy - rise + fall * fall * 700 + fall * 300;
                float open = easeOutBack((t - 0.1f) / 0.25f);
                canopy(c, px, py, open, i);
                face(c, px, py, 29, i);
            }
            // 螺旋桨
            float pr = r + 10;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(pr), Y(cy), 16 * s, paint);
            c.save();
            c.rotate(time * 720, X(pr), Y(cy));
            paint.setColor(0xFF607D8B);
            rect.set(X(pr - 8), Y(cy - 80), X(pr + 8), Y(cy + 80));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            c.restore();
            if (phase == OUT) {
                ui.center(c, "OK 跳伞　" + goneN + " / " + q.b, 800, 740, 44, 0xFF6D5A63);
            }
        }

        /** 小伞：半圆的伞面 + 两根绳子。 */
        private void canopy(Canvas c, float x, float y, float k, int i) {
            if (k <= 0.01f) return;
            float rr = 52 * k * s, cx = X(x), cy = Y(y - 70 * k);
            ui.stroke.setStrokeWidth(4 * s);
            ui.stroke.setColor(0xFF8D6E63);
            c.drawLine(cx - rr, cy, X(x), Y(y - 20), ui.stroke);
            c.drawLine(cx + rr, cy, X(x), Y(y - 20), ui.stroke);
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr);
            path.reset();
            path.arcTo(rect, 180, 180);
            path.close();
            ui.stroke.setStrokeWidth(7 * s);
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(BUB[i % 4]);
            c.drawPath(path, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(cx - rr * 0.35f, cy - rr * 0.5f, rr * 0.14f, paint);
        }

        /** 窗里的小客人：圆圆的脸，五种小动物的耳朵。 */
        private void face(Canvas c, float x, float y, float r, int i) {
            int kind = i % 5;
            float px = X(x), py = Y(y), rr = r * s;
            int col = SKIN[kind];
            paint.setColor(Toon.OUTLINE);
            float o = rr * 0.12f;
            if (kind == 0 || kind == 4) {   // 尖耳朵
                path.reset();
                path.moveTo(px - rr * 0.9f, py - rr * 0.2f); path.lineTo(px - rr * 0.7f, py - rr * 1.25f); path.lineTo(px - rr * 0.1f, py - rr * 0.8f); path.close();
                path.moveTo(px + rr * 0.9f, py - rr * 0.2f); path.lineTo(px + rr * 0.7f, py - rr * 1.25f); path.lineTo(px + rr * 0.1f, py - rr * 0.8f); path.close();
                c.drawPath(path, paint);
            } else if (kind == 2) {   // 长耳朵
                rect.set(px - rr * 0.65f, py - rr * 1.7f, px - rr * 0.2f, py - rr * 0.5f); c.drawRoundRect(rect, rr * 0.25f, rr * 0.25f, paint);
                rect.set(px + rr * 0.2f, py - rr * 1.7f, px + rr * 0.65f, py - rr * 0.5f); c.drawRoundRect(rect, rr * 0.25f, rr * 0.25f, paint);
            } else if (kind == 1) {   // 圆耳朵
                c.drawCircle(px - rr * 0.75f, py - rr * 0.75f, rr * 0.38f + o, paint);
                c.drawCircle(px + rr * 0.75f, py - rr * 0.75f, rr * 0.38f + o, paint);
            }
            c.drawCircle(px, py, rr + o, paint);
            paint.setColor(col);
            if (kind == 0 || kind == 4) {
                path.reset();
                path.moveTo(px - rr * 0.85f, py - rr * 0.25f); path.lineTo(px - rr * 0.7f, py - rr * 1.15f); path.lineTo(px - rr * 0.2f, py - rr * 0.8f); path.close();
                path.moveTo(px + rr * 0.85f, py - rr * 0.25f); path.lineTo(px + rr * 0.7f, py - rr * 1.15f); path.lineTo(px + rr * 0.2f, py - rr * 0.8f); path.close();
                c.drawPath(path, paint);
            } else if (kind == 2) {
                rect.set(px - rr * 0.6f, py - rr * 1.6f, px - rr * 0.25f, py - rr * 0.5f); c.drawRoundRect(rect, rr * 0.2f, rr * 0.2f, paint);
                rect.set(px + rr * 0.25f, py - rr * 1.6f, px + rr * 0.6f, py - rr * 0.5f); c.drawRoundRect(rect, rr * 0.2f, rr * 0.2f, paint);
            } else if (kind == 1) {
                c.drawCircle(px - rr * 0.75f, py - rr * 0.75f, rr * 0.38f, paint);
                c.drawCircle(px + rr * 0.75f, py - rr * 0.75f, rr * 0.38f, paint);
            }
            c.drawCircle(px, py, rr, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(px - rr * 0.35f, py - rr * 0.1f, rr * 0.13f, paint);
            c.drawCircle(px + rr * 0.35f, py - rr * 0.1f, rr * 0.13f, paint);
            rect.set(px - rr * 0.25f, py + rr * 0.1f, px + rr * 0.25f, py + rr * 0.55f);
            ui.stroke.setStrokeWidth(Math.max(2, rr * 0.1f));
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawArc(rect, 20, 140, false, ui.stroke);
            paint.setColor(Color.argb(90, 255, 130, 140));
            c.drawCircle(px - rr * 0.6f, py + rr * 0.3f, rr * 0.16f, paint);
            c.drawCircle(px + rr * 0.6f, py + rr * 0.3f, rr * 0.16f, paint);
        }

        // ---------- 选项

        private void drawOptions(Canvas c) {
            if (phase != PICK && phase != DROP && phase != ASK && phase != RIGHT) return;
            if (q.type == TenData.SEE) return;
            boolean hint = wrongNow >= 2 && (phase == PICK || phase == ASK);
            float base = q.type == TenData.ADD ? qT : phaseT;
            for (int i = 0; i < nOpt; i++) {
                float in = easeOutBack((base - 0.05f - i * 0.07f) / 0.35f);
                if (q.type == TenData.ADD) in = easeOutBack((qT - 0.7f - i * 0.07f) / 0.35f);
                if (in <= 0.01f) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                boolean isAns = i == ansIdx;
                float k = 0.8f * in * (1 + 0.12f * near);
                int al = 255;
                float rot = 0;
                if (dis[i]) { al = 90; k *= 0.9f; }
                if (shake[i] < 0.6f) rot = (float) Math.sin(shake[i] * 30) * 14 * (1 - shake[i] / 0.6f);
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.2f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else al = (int) (255 * (1 - 0.7f * easeInCubic(phaseT / 0.4f)));
                }
                boolean focus = near > 0.5f && (phase == PICK || phase == ASK) && !dis[i];
                boolean glow = (hint || phase == RIGHT) && isAns;
                String lab = String.valueOf(optV[i]);
                if (q.type == TenData.ADD) weight(c, optX(i), 815, k * 0.75f, rot, al, BUB[i % 4], lab, focus, glow);
                else bubble(c, optX(i), 815, k, rot, al, BUB[i % 4], lab, lab.length() >= 2 ? 78 : 92, focus, glow);
            }
            if (phase == PICK || phase == ASK) pointer(c, 800 + (selShown - (nOpt - 1) / 2f) * 250, 730);
        }
    }
}
