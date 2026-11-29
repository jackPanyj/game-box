package com.jack.kitdemo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/** 角色库 / 界面库展示页：◀ ▶ 换动作，OK 弹卡片，▲ 让大家正脸，▼ 转身，V 切视角（自动/侧面/正面），Z 特写。 */
public class KitDemoActivity extends Activity {
    private DemoView v;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        v = new DemoView(this);
        setContentView(v);
        v.setFocusable(true);
        v.requestFocus();
    }

    @Override protected void onPause() { super.onPause(); v.stop(); }
    @Override protected void onResume() { super.onResume(); v.start(); }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && v.key(e.getKeyCode())) return true;
        return super.dispatchKeyEvent(e);
    }

    static class DemoView extends View implements Choreographer.FrameCallback {
        static final int[] POSES = {Toon.IDLE, Toon.WALK, Toon.RUN, Toon.JUMP, Toon.FALL, Toon.HAPPY, Toon.SAD, Toon.HURT,
                Toon.WAVE, Toon.SIT, Toon.THINK, Toon.SLEEP};
        static final String[] NAMES = {"站着", "走路", "跑步", "起跳", "下落", "开心", "难过", "受伤", "挥手", "坐下", "想一想", "睡觉"};
        final Ui ui = new Ui();
        final Toon[] kids = new Toon[7];
        final Critter[] pets = {Critter.cat(), Critter.bear(), Critter.bunny(), Critter.dog(), Critter.fox(),
                Critter.mouse(), Critter.chick(), Critter.frog(), Critter.slime(), Critter.monster()};
        int base;
        long last;
        boolean running, card;
        int zoom;
        boolean slow;
        int viewMode;
        float cardT, score, shown, bump, focus0 = 1, focus1;
        int sel;
        float s = 1, ox, oy;

        DemoView(Context c) {
            super(c);
            int[][] look = {
                    // skin, hair, shirt, pants, shoes, hairStyle, hat, hatColor
                    {0xFFFFDDC1, 0xFF5D4037, 0xFF42A5F5, 0xFF3F51B5, 0xFFFF7043, Toon.HAIR_SHORT, Toon.HAT_NONE, 0},
                    {0xFFFFE0CC, 0xFF3E2723, 0xFFFF7FAA, 0xFF8E6CEF, 0xFFFFFFFF, Toon.HAIR_PIGTAIL, Toon.HAT_NONE, 0},
                    {0xFFF1C7A5, 0xFF212121, 0xFF66BB6A, 0xFF5D4037, 0xFFFFCA28, Toon.HAIR_SHORT, Toon.HAT_CAP, 0xFFE53935},
                    {0xFFFFDDC1, 0xFFFFB300, 0xFFFFCA28, 0xFF26A69A, 0xFF7E57C2, Toon.HAIR_BOB, Toon.HAT_NONE, 0},
                    {0xFFD9A57E, 0xFF4E342E, 0xFFEF5350, 0xFF455A64, 0xFF263238, Toon.HAIR_SPIKY, Toon.HAT_HELMET, 0xFF29B6F6},
                    {0xFFFFE6D5, 0xFF8D6E63, 0xFFAB47BC, 0xFF3949AB, 0xFFFF8A65, Toon.HAIR_BUN, Toon.HAT_NONE, 0},
                    {0xFFFFDDC1, 0xFF5D4037, 0xFFFFFFFF, 0xFF546E7A, 0xFF6D4C41, Toon.HAIR_SHORT, Toon.HAT_CHEF, 0},
            };
            for (int i = 0; i < kids.length; i++) {
                Toon k = new Toon();
                int[] l = look[i];
                k.skin = l[0]; k.hair = l[1]; k.shirt = l[2]; k.pants = l[3]; k.shoes = l[4];
                k.hairStyle = l[5]; k.hat = l[6]; if (l[7] != 0) k.hatColor = l[7];
                k.skirt = i == 1 || i == 5; k.shorts = i == 2;
                k.rebuild();
                k.face = i % 2 == 0 ? 1 : -1;
                k.snapFace();
                kids[i] = k;
            }
            kids[4].holding = true;
            kids[4].aim = 15;
            kids[4].hand = new Toon.Hand() {
                @Override public void draw(Canvas c, Paint p) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-6, -13, 50, 13, 12, 12, p);
                    p.setColor(0xFF4FC3F7);
                    c.drawRoundRect(-2, -9, 46, 9, 9, 9, p);
                    p.setColor(Color.argb(150, 255, 255, 255));
                    c.drawCircle(52, -4, 6, p);
                }
            };
            applyPoses();
        }

        void applyPoses() {
            for (int i = 0; i < kids.length; i++) kids[i].pose = POSES[(base + i) % POSES.length];
            for (int i = 0; i < pets.length; i++) pets[i].pose = POSES[(base + i) % POSES.length];
        }

        boolean key(int code) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (card) sel = 1; else { base = (base + 1) % POSES.length; applyPoses(); score += 10; bump = 1; } return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: if (card) sel = 0; else { base = (base + POSES.length - 1) % POSES.length; applyPoses(); } return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    for (Toon k : kids) k.lookFront = !k.lookFront;
                    for (Critter k : pets) k.lookFront = !k.lookFront;
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    for (Toon k : kids) k.face = -k.face;
                    for (Critter k : pets) k.face = -k.face;
                    return true;
                case KeyEvent.KEYCODE_V:
                    viewMode = (viewMode + 1) % 3;
                    for (Toon k : kids) k.view = new int[]{Toon.VIEW_AUTO, Toon.VIEW_SIDE, Toon.VIEW_FRONT}[viewMode];
                    return true;
                case KeyEvent.KEYCODE_S:
                    slow = !slow;
                    return true;
                case KeyEvent.KEYCODE_Z:
                    zoom = (zoom + 1) % 4;
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    card = !card; cardT = 0;
                    for (Toon k : kids) k.land(1);
                    for (Critter k : pets) k.land(1);
                    ui.fx.burst(800, 300, 0xFFFFCA28, 18);
                    ui.fx.burst(800, 300, 0, 24, Ui.Fx.CONFETTI);
                    ui.fx.text(800, 260, "+100", 0xFFFF7043);
                    return true;
            }
            return false;
        }

        void start() { running = true; last = 0; Choreographer.getInstance().postFrameCallback(this); }
        void stop() { running = false; Choreographer.getInstance().removeFrameCallback(this); }

        @Override
        public void doFrame(long nanos) {
            if (!running) return;
            float dt = last == 0 ? 0.016f : (nanos - last) / 1e9f;
            last = nanos;
            for (Toon k : kids) k.update(slow ? dt * 0.08f : dt);
            for (Critter k : pets) k.update(dt);
            ui.fx.update(dt);
            cardT += dt;
            shown = Ui.approach(shown, score, 10, dt);
            bump = Math.max(0, bump - dt * 3);
            focus0 = Ui.approach(focus0, sel == 0 ? 1 : 0, 14, dt);
            focus1 = Ui.approach(focus1, sel == 1 ? 1 : 0, 14, dt);
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / Ui.W, h / Ui.H);
            ox = (w - Ui.W * s) / 2; oy = (h - Ui.H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            ui.sky(c, 0xFF8FD3FF, 0xFFE6F6FF);
            ui.cloud(c, 260, 150, 220, 200);
            ui.cloud(c, 1250, 110, 180, 170);
            // 草地
            ui.p.setColor(0xFF9CCC65);
            c.drawRect(0, ui.Y(470), getWidth(), getHeight(), ui.p);
            ui.p.setColor(0xFF8BC34A);
            c.drawRect(0, ui.Y(790), getWidth(), getHeight(), ui.p);

            ui.pill(c, 30, 26, 300, "⭐", "得分 " + Math.round(shown), 0xFFFF9F43, bump);
            ui.pill(c, 350, 26, 260, "❤", "命 3", 0xFFFF5C8A, 0);
            ui.pill(c, 1290, 26, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            ui.label(c, "动作：" + NAMES[base] + " …  ◀ ▶ 换动作   ▲ 正脸   ▼ 转身   V 视角:" + new String[]{"自动", "侧面", "正面"}[viewMode] + "   OK 卡片", 800, 135, 34, 0xFF3B2A2F, Color.WHITE, Paint.Align.CENTER);

            if (zoom > 0) {
                int off = new int[]{0, 0, 3, 4}[zoom];
                for (int i = 0; i < 3; i++) {
                    float x = 330 + i * 470;
                    kids[off + i].draw(c, ui.X(x), ui.Y(780), 560 * s);
                    ui.center(c, NAMES[(base + off + i) % POSES.length], x, 840, 32, 0xFF33691E);
                }
                ui.fx.draw(c);
                return;
            }
            for (int i = 0; i < kids.length; i++) {
                float x = 140 + i * 220;
                kids[i].draw(c, ui.X(x), ui.Y(440), 240 * s);
                ui.center(c, NAMES[(base + i) % POSES.length], x, 500, 28, 0xFF33691E);
            }
            for (int i = 0; i < pets.length; i++) {
                float x = 110 + i * 153;
                pets[i].draw(c, ui.X(x), ui.Y(770), 170 * s);
                ui.center(c, NAMES[(base + i) % POSES.length], x, 830, 26, 0xFF33691E);
            }
            ui.fx.draw(c);

            if (card) {
                ui.beginCard(c, cardT, 900, 560, 0xFFFF9F43);
                ui.title(c, "真棒！", 800, 300, 84, 0xFFFF7043);
                ui.stars(c, 800, 400, 2, 3, cardT);
                ui.button(c, 650, 530, 240, 86, "再玩一次", 0xFF4CAF50, focus0);
                ui.button(c, 950, 530, 240, 86, "下一关", 0xFF42A5F5, focus1);
                ui.hints(c, 640, "▲ 音乐", "▼ 音效", "返回 退出");
                ui.endCard(c);
            }
        }
    }
}
