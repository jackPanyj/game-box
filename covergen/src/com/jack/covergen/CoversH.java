package com.jack.covergen;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.List;

/** 封面第 H 组：2026-12 从 archive 恢复的 6 个游戏（冰上滑滑、找规律、小动物住哪里、比一比、量词和反义词、小怪物伙伴）。 */
final class CoversH {

    /** 小企鹅：深蓝身体、白肚皮、橙色嘴巴和脚。 */
    static Critter penguin() {
        Critter k = new Critter();
        k.body = 0xFF34495E; k.belly = 0xFFFFFFFF; k.accent = 0xFFFF9A3D; k.inner = 0xFFFFB6C8;
        k.shape = Critter.SHAPE_BLOB; k.ears = Critter.EAR_NONE; k.tail = Critter.TAIL_NONE;
        k.beak = true; k.wings = true; k.rebuild();
        return k;
    }

    /** 小鱼（朝右），中心 (x, y)，身长 2r。 */
    static void fish(Kit k, float x, float y, float r, int col) {
        CoversA.poly(k, Toon.dark(col, 0.85f), x - r * 0.8f, y, x - r * 1.5f, y - r * 0.6f, x - r * 1.5f, y + r * 0.6f);
        CoversA.oval(k, x - r, y - r * 0.62f, x + r, y + r * 0.62f, col);
        CoversA.fcirc(k, x + r * 0.45f, y - r * 0.12f, r * 0.15f, Toon.OUTLINE);
        CoversA.fcirc(k, x + r * 0.5f, y - r * 0.17f, r * 0.05f, Color.WHITE);
    }

    /** 粗描边的大字符（只用来画 ? < > 这类符号，不写字）。 */
    static void glyph(Kit k, String g, float x, float y, float size, int col) {
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        t.setTextSize(size * k.s);
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(size * 0.1f * k.s); t.setStrokeJoin(Paint.Join.ROUND); t.setColor(Toon.OUTLINE);
        k.c.drawText(g, k.X(x), k.Y(y + size * 0.36f), t);
        t.setStyle(Paint.Style.FILL); t.setColor(col);
        k.c.drawText(g, k.X(x), k.Y(y + size * 0.36f), t);
    }

    /** 一座小房子：底边中心 (x, b)，宽 w。 */
    static void house(Kit k, float x, float b, float w, int wall, int roof) {
        float h = w * 0.8f;
        k.box(x - w / 2, b - h, x + w / 2, b, 10, wall);
        CoversA.poly(k, roof, x - w / 2 - 26, b - h + 6, x, b - h - w * 0.5f, x + w / 2 + 26, b - h + 6);
        k.box(x - w * 0.14f, b - h * 0.5f, x + w * 0.14f, b, 10, Toon.dark(wall, 0.6f));
        k.box(x - w * 0.38f, b - h * 0.78f, x - w * 0.2f, b - h * 0.6f, 6, 0xFFFFF59D);
        k.box(x + w * 0.2f, b - h * 0.78f, x + w * 0.38f, b - h * 0.6f, 6, 0xFFFFF59D);
    }

    static void register(List<Cover> out) {
        // 冰上滑滑：浅蓝冰面格子，小企鹅张开翅膀滑过去留下速度线，前面一串小鱼通向雪屋，旁边两块石头
        out.add(new Cover() {
            public String id() { return "tvice"; }
            public void draw(Kit k) {
                k.bg(0xFF8FD3F4, 0xFFE3F6FF);
                CoversA.puffCloud(k, 260, 140, 240, 0xEEFFFFFF);
                CoversA.puffCloud(k, 1320, 110, 200, 0xDDFFFFFF);
                CoversA.hills(k, 300, 90, 160, 40, 900, 0xFFF5FBFF);   // 远处雪山
                CoversA.frect(k, -20, 470, 1620, 920, 0, 0xFFBFE8FA);   // 冰面
                for (int i = 0; i <= 8; i++) CoversA.line(k, -20 + i * 205, 470, -260 + i * 260, 920, 3, 0x66FFFFFF);
                for (int j = 0; j < 4; j++) CoversA.line(k, -20, 520 + j * 110, 1620, 520 + j * 110, 3, 0x66FFFFFF);
                for (int i = 0; i < 6; i++) CoversA.frect(k, 120 + i * 230, 600 + (i % 2) * 120, 220 + i * 230, 612 + (i % 2) * 120, 6, 0xAAFFFFFF);
                // 雪屋（右边）
                CoversA.oval(k, 1180, 330, 1500, 620, 0xFFFFFFFF);
                CoversA.frect(k, 1180, 560, 1500, 640, 0, 0xFFBFE8FA);
                for (int r = 0; r < 3; r++) CoversA.line(k, 1200, 400 + r * 60, 1480, 400 + r * 60, 3, 0x553E7FA8);
                k.box(1300, 470, 1380, 600, 40, 0xFF5C8DB8);
                // 石头
                CoversA.oval(k, 60, 640, 230, 760, 0xFF9AA5B1);
                CoversA.oval(k, 1440, 700, 1590, 800, 0xFF9AA5B1);
                // 一串小鱼
                for (int i = 0; i < 4; i++) fish(k, 760 + i * 120, 600 - i * 6, 34, i % 2 == 0 ? 0xFFFF8A65 : 0xFFFFB74D);
                // 企鹅在滑
                k.speed(330, 520, 3, 0xCCFFFFFF);
                Critter p = penguin();
                p.pose = Toon.HAPPY; p.lookFront = true; p.mood = Toon.EXCITED;
                Kit.warm(p, 0.4f);
                k.shadow(500, 700, 140, 22);
                k.critter(p, 500, 700, 380);
                k.spark(660, 380, 26, 0xFFFFFFFF);
                k.spark(1110, 300, 20, 0xFFFFFFFF);
                k.spark(860, 470, 16, 0xFFFFFFFF);
            }
        });

        // 找规律：一串 红圆 蓝方 红圆 蓝方 ? 摆在木架上，下面三张答案卡，中间那张亮着；小熊歪头在想
        out.add(new Cover() {
            public String id() { return "tvpattern"; }
            public void draw(Kit k) {
                k.bg(0xFFFFE0B2, 0xFFFFF8E1);
                k.blob(200, 160, 220, 0x33FFFFFF);
                k.blob(1450, 760, 260, 0x33FFB74D);
                k.box(140, 250, 1460, 300, 20, 0xFFA1887F);   // 木架
                float y = 170;
                for (int i = 0; i < 5; i++) {
                    float x = 260 + i * 270;
                    k.box(x - 105, y - 105, x + 105, y + 105, 30, 0xFFFFFBF3);
                    if (i == 4) { CoversA.frect(k, x - 92, y - 92, x + 92, y + 92, 22, 0xFFFFF3C4); glyph(k, "?", x, y, 170, 0xFFFFA726); }
                    else if (i % 2 == 0) k.ball(x, y, 62, 0xFFEF5350);
                    else k.box(x - 58, y - 58, x + 58, y + 58, 14, 0xFF42A5F5);
                }
                // 三张答案卡
                for (int i = 0; i < 3; i++) {
                    float x = 820 + i * 240, cy = 560;
                    boolean on = i == 1;
                    if (on) k.blob(x, cy, 150, 0x55FFF176);
                    k.c.save(); k.c.rotate((i - 1) * 6, k.X(x), k.Y(cy));
                    k.box(x - 95, cy - 120, x + 95, cy + 120, 28, on ? 0xFFC8F2C2 : 0xFFFFFFFF);
                    if (i == 0) k.star(x, cy, 62, 0xFFFFD54F);
                    else if (i == 1) k.ball(x, cy, 62, 0xFFEF5350);
                    else CoversA.poly(k, 0xFF66BB6A, x, cy - 66, x + 66, cy + 52, x - 66, cy + 52);
                    k.c.restore();
                }
                Critter b = Critter.bear();
                b.pose = Toon.THINK; b.lookFront = true; b.mood = Toon.HMM;
                Kit.warm(b, 0.5f);
                k.critter(b, 350, 860, 470);
                glyph(k, "?", 560, 430, 90, 0xFFFFFFFF);
                k.spark(1050, 410, 26, 0xFFFFFFFF);
                k.spark(1460, 420, 18, 0xFFFFFFFF);
            }
        });

        // 小动物住哪里：一排三座彩色小房子，小猫从红房子窗口探头，小狗站在绿房子门口，小兔子拿着放大镜看线索卡
        out.add(new Cover() {
            public String id() { return "tvwho"; }
            public void draw(Kit k) {
                k.bg(0xFFA7D8F5, 0xFFE8F6FF);
                CoversA.puffCloud(k, 300, 120, 220, 0xEEFFFFFF);
                CoversA.puffCloud(k, 1250, 150, 180, 0xDDFFFFFF);
                CoversA.hills(k, 560, 70, 180, 0, 900, 0xFFA5D6A7);
                CoversA.frect(k, -20, 700, 1620, 920, 0, 0xFF81C784);
                int[] wall = {0xFFEF9A9A, 0xFFFFF59D, 0xFFA5D6A7}, roof = {0xFFE53935, 0xFFFFA726, 0xFF43A047};
                for (int i = 0; i < 3; i++) house(k, 640 + i * 320, 720, 240, wall[i], roof[i]);
                Critter cat = Critter.cat();
                cat.pose = Toon.HAPPY; cat.lookFront = true; Kit.warm(cat, 0.4f);
                k.critter(cat, 640, 780, 200);
                Critter dog = Critter.dog();
                dog.pose = Toon.WAVE; dog.lookFront = true; Kit.warm(dog, 0.4f);
                k.critter(dog, 1280, 860, 240);
                // 线索卡 + 小兔子
                k.c.save(); k.c.rotate(-8, k.X(250), k.Y(330));
                k.box(110, 200, 390, 460, 26, 0xFFFFFBF3);
                k.ball(180, 280, 34, 0xFFFFB347);
                CoversA.line(k, 230, 280, 300, 280, 10, Toon.OUTLINE);
                CoversA.poly(k, Toon.OUTLINE, 300, 262, 330, 280, 300, 298);
                k.box(250, 360, 330, 420, 8, 0xFFE53935);
                k.c.restore();
                Critter bun = Critter.bunny();
                bun.pose = Toon.THINK; bun.lookFront = true; bun.mood = Toon.HMM; Kit.warm(bun, 0.5f);
                k.critter(bun, 290, 870, 330);
                // 放大镜
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(16 * k.s); k.p.setColor(Toon.OUTLINE);
                k.c.drawCircle(k.X(430), k.Y(560), 56 * k.s, k.p);
                k.p.setStrokeWidth(10 * k.s); k.p.setColor(0xFF8D6E63);
                k.c.drawCircle(k.X(430), k.Y(560), 56 * k.s, k.p);
                k.p.setStyle(Paint.Style.FILL);
                CoversA.fcirc(k, 430, 560, 50, 0x66E1F5FE);
                CoversA.line(k, 470, 600, 530, 670, 18, 0xFF8D6E63);
                k.spark(1450, 300, 24, 0xFFFFFFFF);
                k.spark(560, 300, 18, 0xFFFFFFFF);
            }
        });

        // 比一比：跷跷板左边坐着大熊沉下去，右边小老鼠翘起来；左上大小两个苹果并排、顶线虚线
        out.add(new Cover() {
            public String id() { return "tvcompare"; }
            public void draw(Kit k) {
                k.bg(0xFFFFF59D, 0xFFFFFDE7);
                k.blob(1400, 160, 240, 0x40FFFFFF);
                CoversA.hills(k, 640, 60, 200, 80, 900, 0xFFC5E1A5);
                CoversA.frect(k, -20, 760, 1620, 920, 0, 0xFFAED581);
                // 跷跷板（左低右高）
                CoversA.poly(k, 0xFF8D6E63, 800, 640, 870, 780, 730, 780);
                k.c.save(); k.c.rotate(-12, k.X(800), k.Y(640));
                k.box(330, 612, 1270, 652, 16, 0xFFFFB74D);
                k.c.restore();
                Critter big = Critter.bear();   // 重的大熊坐在沉下去的左边
                big.pose = Toon.SIT; big.lookFront = true; big.mood = Toon.JOY; Kit.warm(big, 0.4f);
                k.critter(big, 470, 700, 330);
                Critter m = Critter.mouse();    // 轻的小老鼠被翘到右边高处
                m.pose = Toon.HAPPY; m.lookFront = true; m.mood = Toon.WOW; Kit.warm(m, 0.4f);
                k.critter(m, 1150, 545, 170);
                // 大小两个苹果并排 + 顶线
                k.ball(1080, 230, 100, 0xFFEF5350);
                k.ball(1330, 280, 50, 0xFFEF5350);
                CoversA.line(k, 1080, 130, 1080, 100, 10, 0xFF6D4C41);
                CoversA.line(k, 1330, 230, 1330, 212, 8, 0xFF6D4C41);
                for (int i = 0; i < 9; i++) CoversA.line(k, 970 + i * 52, 130, 996 + i * 52, 130, 6, 0x99E65100);
                k.star(260, 220, 40, 0xFFFFD54F);
                k.spark(700, 260, 26, 0xFFFFFFFF);
                k.spark(1480, 450, 20, 0xFFFFFFFF);
            }
        });

        // 量词和反义词：小兔子老师站在一边，小猫撑着降落伞飘下来，下面三只彩色篮子，中间那只亮着；右下两张翻开的配对牌
        out.add(new Cover() {
            public String id() { return "tvmeasure"; }
            public void draw(Kit k) {
                k.bg(0xFFB3E5FC, 0xFFF1F8E9);
                CoversA.puffCloud(k, 1300, 130, 220, 0xEEFFFFFF);
                CoversA.puffCloud(k, 300, 90, 160, 0xDDFFFFFF);
                CoversA.frect(k, -20, 780, 1620, 920, 0, 0xFF9CCC65);
                // 降落伞 + 小猫
                float px = 800, py = 170;
                Path chute = new Path();
                k.r.set(k.X(px - 190), k.Y(py - 120), k.X(px + 190), k.Y(py + 120));
                chute.arcTo(k.r, 180, 180); chute.close();
                k.shape(chute, 0xFFFF8A80);
                for (int i = -1; i <= 1; i++) CoversA.line(k, px + i * 63, py - 110, px + i * 63, py, 6, 0x88FFFFFF);
                for (int i = 0; i < 4; i++) CoversA.line(k, px - 180 + i * 120, py, px - 40 + i * 27, py + 200, 4, Toon.OUTLINE);
                Critter cat = Critter.cat();
                cat.pose = Toon.HAPPY; cat.lookFront = true; cat.mood = Toon.EXCITED; Kit.warm(cat, 0.4f);
                k.critter(cat, px, py + 320, 200);
                // 三只篮子
                int[] bc = {0xFFFFB74D, 0xFF81D4FA, 0xFFCE93D8};
                for (int i = 0; i < 3; i++) {
                    float x = 540 + i * 260;
                    if (i == 1) k.blob(x, 700, 150, 0x66FFF176);
                    CoversA.poly(k, bc[i], x - 110, 630, x + 110, 630, x + 85, 780, x - 85, 780);
                    for (int j = 0; j < 3; j++) CoversA.line(k, x - 95 + j * 6, 670 + j * 38, x + 95 - j * 6, 670 + j * 38, 4, 0x55000000);
                    CoversA.frect(k, x - 120, 616, x + 120, 642, 12, Toon.dark(bc[i], 0.8f));
                }
                // 兔子老师
                Critter t = Critter.bunny();
                t.pose = Toon.WAVE; t.lookFront = true; t.mood = Toon.JOY; Kit.warm(t, 0.5f);
                k.critter(t, 220, 860, 380);
                // 右下两张配对牌：大苹果 / 小苹果
                for (int i = 0; i < 2; i++) {
                    float x = 1340 + i * 150, cy = 560 + i * 30;
                    k.c.save(); k.c.rotate(-6 + i * 12, k.X(x), k.Y(cy));
                    k.box(x - 65, cy - 90, x + 65, cy + 90, 18, 0xFFFFFBF3);
                    k.ball(x, cy, i == 0 ? 46 : 22, 0xFFEF5350);
                    k.c.restore();
                }
                k.star(1415, 430, 30, 0xFFFFD54F);
            }
        });

        // 小怪物伙伴：小镇路口，小男孩挥手，身边跟着紫色独眼小怪物和蓝色小史莱姆，草丛里探出一只小怪物
        out.add(new Cover() {
            public String id() { return "tvmonster"; }
            public void draw(Kit k) {
                k.bg(0xFF90CAF9, 0xFFE3F2FD);
                CoversA.puffCloud(k, 260, 130, 220, 0xEEFFFFFF);
                CoversA.puffCloud(k, 1150, 90, 180, 0xDDFFFFFF);
                CoversA.hills(k, 470, 80, 190, 30, 900, 0xFFA5D6A7);
                house(k, 1300, 560, 220, 0xFFFFE0B2, 0xFFE57373);
                house(k, 1520, 600, 160, 0xFFB3E5FC, 0xFF5C6BC0);
                CoversA.frect(k, -20, 600, 1620, 920, 0, 0xFF8BC34A);
                CoversA.poly(k, 0xFFE6CFA0, 620, 600, 980, 600, 1240, 920, 360, 920);   // 小路
                // 草丛
                for (int i = 0; i < 5; i++) CoversA.fcirc(k, 120 + i * 70, 720 - (i % 2) * 20, 70, 0xFF558B2F);
                Critter wild = Critter.slime();
                wild.body = 0xFFFFB74D; wild.belly = 0xFFFFE0B2; wild.rebuild();
                wild.pose = Toon.HAPPY; wild.lookFront = true; Kit.warm(wild, 0.3f);
                k.critter(wild, 260, 700, 150);
                for (int i = 0; i < 6; i++) CoversA.fcirc(k, 90 + i * 66, 760, 58, 0xFF689F38);
                // 男孩
                Toon a = new Toon();
                a.shirt = 0xFFFFCA28; a.pants = 0xFF1E88E5; a.shoes = 0xFFE53935; a.hat = Toon.HAT_CAP; a.hatColor = 0xFFE53935;
                a.hairStyle = Toon.HAIR_SHORT; a.hair = 0xFF4E342E; a.rebuild();
                a.pose = Toon.WAVE; a.face = 1; a.lookFront = true; a.mood = Toon.EXCITED;
                Kit.warm(a, 0.5f);
                k.toon(a, 800, 820, 460);
                Critter mon = Critter.monster();
                mon.pose = Toon.HAPPY; mon.lookFront = true; mon.mood = Toon.EXCITED; Kit.warm(mon, 0.4f);
                k.critter(mon, 1040, 840, 260);
                Critter sl = Critter.slime();
                sl.pose = Toon.JUMP; sl.lookFront = true; Kit.warm(sl, 0.3f);
                k.critter(sl, 580, 800, 190);
                k.star(1000, 470, 30, 0xFFFFD54F);
                k.spark(560, 470, 22, 0xFFFFFFFF);
                k.spark(1180, 350, 18, 0xFFFFFFFF);
            }
        });
    }
}
