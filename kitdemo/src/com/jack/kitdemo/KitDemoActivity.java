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

/** 角色库 / 界面库展示页：◀ ▶ 换动作，OK 弹卡片，▲ 让大家正脸，▼ 转身，V 切视角（自动/侧面/正面），
 *  Z 特写（第 5 档 = 一个人的 12 个动作，G 换人），A 换衣柜（另一套发型帽子），M 大家同一个动作，S 慢动作。 */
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
        int zoom, wardrobe, galleryKid;
        final Toon[] gallery = new Toon[12];
        boolean slow, same;
        int viewMode;
        float cardT, score, shown, bump, focus0 = 1, focus1;
        int sel;
        float s = 1, ox, oy;

        DemoView(Context c) {
            super(c);
            for (int i = 0; i < kids.length; i++) kids[i] = new Toon();
            dress();
            applyPoses();
        }

        /** 两套衣柜：0 = 设定集里的 6 个小朋友 + 1 个拿水枪的；1 = 其余发型和帽子。 */
        void dress() {
            // skin, hair, shirt, pants, shoes, hairStyle, hat, hatColor, flags(1 裙 2 短裤 4 眼镜 8 雀斑 16 围巾), tie
            int[][] look = wardrobe == 0 ? new int[][]{
                    {0xFFF9D3B4, 0xFF6B432B, 0xFF5BB8EA, 0xFF3F4F8F, 0xFFFF8A3D, Toon.HAIR_SPIKY, Toon.HAT_NONE, 0, 0, 0},
                    {0xFF9A6240, 0xFF2A2024, 0xFFA98BE0, 0xFFB79CEC, 0xFFFF8FB3, Toon.HAIR_BUNS, Toon.HAT_NONE, 0, 1, 0xFFFF8FB3},
                    {0xFFE9B58A, 0xFF5A3A28, 0xFFFFF6E6, 0xFF4A86D0, 0xFFF5F0E6, Toon.HAIR_SHORT, Toon.HAT_CAP, 0xFFEF5B4D, 0, 0},
                    {0xFFFFE0C8, 0xFFD7612F, 0xFF78C46B, 0xFFF2644F, 0xFFF5C542, Toon.HAIR_PONY, Toon.HAT_NONE, 0, 1 | 8, 0xFFFFD35A},
                    {0xFFB9794B, 0xFF2B2024, 0xFF2FA6A0, 0xFFC9A66B, 0xFF5BB8EA, Toon.HAIR_CURLY, Toon.HAT_NONE, 0, 4, 0},
                    {0xFFF0C09A, 0xFF26222E, 0xFFFF8FB3, 0xFFFFF1D6, 0xFF8D6FD0, Toon.HAIR_BOB, Toon.HAT_BEANIE, 0xFF6FD3C0, 16, 0},
                    {0xFFF9D3B4, 0xFF5A3A28, 0xFFEF5B4D, 0xFF4A5A8F, 0xFF3A3A48, Toon.HAIR_SHORT, Toon.HAT_HELMET, 0xFF5BB8EA, 2, 0},
            } : new int[][]{
                    {0xFFFFE0C8, 0xFF5A3A28, 0xFFFF9A3D, 0xFF4A86D0, 0xFFFFFFFF, Toon.HAIR_PIGTAIL, Toon.HAT_NONE, 0, 1, 0xFFFF5C8A},
                    {0xFFF0C09A, 0xFF6B432B, 0xFF78C46B, 0xFF5A4A8F, 0xFFFF8A3D, Toon.HAIR_BUN, Toon.HAT_NONE, 0, 0, 0xFFEF5B4D},
                    {0xFFE9B58A, 0xFF26222E, 0xFFA98BE0, 0xFF3F4F8F, 0xFFFFD35A, Toon.HAIR_BOB, Toon.HAT_NONE, 0, 1 | 8, 0},
                    {0xFFF9D3B4, 0xFFE8B04A, 0xFFEF5B4D, 0xFF3F4F8F, 0xFF8D6FD0, Toon.HAIR_SHORT, Toon.HAT_CROWN, 0, 0, 0},
                    {0xFFFFE0C8, 0xFF6B432B, 0xFFFFFFFF, 0xFF546E7A, 0xFF6D4C41, Toon.HAIR_SHORT, Toon.HAT_CHEF, 0, 0, 0},
                    {0xFFB9794B, 0xFF2B2024, 0xFF5BB8EA, 0xFFFFD166, 0xFFFF8FB3, Toon.HAIR_NONE, Toon.HAT_BEANIE, 0xFFFF8FB3, 2 | 16, 0},
                    {0xFF9A6240, 0xFF2A2024, 0xFFFFC247, 0xFF2FA6A0, 0xFFF5F0E6, Toon.HAIR_SPIKY, Toon.HAT_CAP, 0xFF2FA6A0, 4, 0},
            };
            for (int i = 0; i < kids.length; i++) {
                Toon k = kids[i];
                int[] l = look[i];
                k.skin = l[0]; k.hair = l[1]; k.shirt = l[2]; k.pants = l[3]; k.shoes = l[4];
                k.hairStyle = l[5]; k.hat = l[6]; if (l[7] != 0) k.hatColor = l[7];
                k.skirt = (l[8] & 1) != 0; k.shorts = (l[8] & 2) != 0; k.glasses = (l[8] & 4) != 0;
                k.freckles = (l[8] & 8) != 0; k.scarf = (l[8] & 16) != 0;
                if (l[9] != 0) k.tieColor = l[9];
                k.tights = wardrobe == 0 && i == 1 ? 0xFFFFD166 : wardrobe == 0 && i == 3 ? 0xFF4A5A8F : 0;
                k.rebuild();
                k.face = i % 2 == 0 ? 1 : -1;
                k.holding = false; k.hand = null;
                k.snapFace();
            }
            Toon gun = kids[6];
            gun.holding = true;
            gun.aim = 15;
            gun.hand = new Toon.Hand() {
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
        }

        /** 一个小朋友的 12 个动作排两行（Z 切到第 5 档，G 换人）。 */
        void buildGallery() {
            Toon src = kids[galleryKid];
            for (int i = 0; i < 12; i++) {
                Toon k = new Toon();
                k.skin = src.skin; k.hair = src.hair; k.shirt = src.shirt; k.pants = src.pants; k.shoes = src.shoes;
                k.hairStyle = src.hairStyle; k.hat = src.hat; k.hatColor = src.hatColor; k.skirt = src.skirt; k.shorts = src.shorts;
                k.glasses = src.glasses; k.freckles = src.freckles; k.scarf = src.scarf; k.tieColor = src.tieColor; k.tights = src.tights;
                k.rebuild();
                k.pose = POSES[i];
                k.snapFace();
                gallery[i] = k;
            }
        }

        void applyPoses() {
            for (int i = 0; i < kids.length; i++) kids[i].pose = POSES[(base + (same ? 0 : i)) % POSES.length];
            for (int i = 0; i < pets.length; i++) pets[i].pose = POSES[(base + i) % POSES.length];
        }

        boolean key(int code) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (card) sel = 1; else { base = (base + 1) % POSES.length; applyPoses(); score += 10; bump = 1; } return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: if (card) sel = 0; else { base = (base + POSES.length - 1) % POSES.length; applyPoses(); } return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    for (Toon k : kids) k.lookFront = !k.lookFront;
                    for (Toon k : gallery) if (k != null) k.lookFront = kids[0].lookFront;
                    for (Critter k : pets) k.lookFront = !k.lookFront;
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    for (Toon k : kids) k.face = -k.face;
                    for (Toon k : gallery) if (k != null) k.face = -k.face;
                    for (Critter k : pets) k.face = -k.face;
                    return true;
                case KeyEvent.KEYCODE_V:
                    viewMode = (viewMode + 1) % 3;
                    for (Toon k : kids) k.view = new int[]{Toon.VIEW_AUTO, Toon.VIEW_SIDE, Toon.VIEW_FRONT}[viewMode];
                    for (Toon k : gallery) if (k != null) k.view = kids[0].view;
                    return true;
                case KeyEvent.KEYCODE_S:
                    slow = !slow;
                    return true;
                case KeyEvent.KEYCODE_Z:
                    zoom = (zoom + 1) % 5;
                    return true;
                case KeyEvent.KEYCODE_M:
                    same = !same; applyPoses();
                    return true;
                case KeyEvent.KEYCODE_A:
                    wardrobe = 1 - wardrobe; dress();
                    return true;
                case KeyEvent.KEYCODE_G:
                    galleryKid = (galleryKid + 1) % 7; gallery[0] = null;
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
            if (zoom == 4) {
                if (gallery[0] == null) buildGallery();
                for (Toon k : gallery) k.update(slow ? dt * 0.08f : dt);
            }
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

            if (zoom == 4) {
                for (int i = 0; i < 12; i++) {
                    float x = 150 + (i % 6) * 260, y = i < 6 ? 432 : 812;
                    gallery[i].draw(c, ui.X(x), ui.Y(y), 255 * s);
                    ui.center(c, NAMES[i], x, y + 42, 28, 0xFF33691E);
                }
                return;
            }
            if (zoom > 0) {
                int off = new int[]{0, 0, 3, 4}[zoom];
                for (int i = 0; i < 3; i++) {
                    float x = 330 + i * 470;
                    kids[off + i].draw(c, ui.X(x), ui.Y(780), 560 * s);
                    ui.center(c, NAMES[(base + (same ? 0 : off + i)) % POSES.length], x, 840, 32, 0xFF33691E);
                }
                ui.fx.draw(c);
                return;
            }
            for (int i = 0; i < kids.length; i++) {
                float x = 140 + i * 220;
                kids[i].draw(c, ui.X(x), ui.Y(440), 240 * s);
                ui.center(c, NAMES[(base + (same ? 0 : i)) % POSES.length], x, 500, 28, 0xFF33691E);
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
