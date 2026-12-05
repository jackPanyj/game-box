package com.jack.tvenglish;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.Log;

import java.util.HashSet;

/**
 * 单词图：每个 pic 词一张代码画的小图（不放图片文件）。
 * 统一风格：深色描边 Toon.OUTLINE（约为尺寸的 2%）+ 上亮下暗 + 一小块白色高光；人物用 Toon，猫狗用 Critter。
 * 坐标是 200×200 的“小图空间”，中心 (0,0)，y 向下，图都画在 ±95 以内。
 * 每帧调用不 new 对象：画笔、路径、渐变都是静态复用；人物和小动物按 key 缓存，建好后一次摆好姿势，之后只画不更新。
 * Unit 4 的五官、形容词在 PicsBody，Unit 5～6 的饮料、水果、食物在 PicsFood，都从这里的 draw / has 进。
 * 只在 UI 线程用（静态画笔、路径、缓存都不加锁）。第一次画人物/小动物会建对象，标题卡时先调 warm() 预热。
 */
final class Pics {
    private static final String TAG = "Pics";
    static final int INK = Toon.OUTLINE;
    static final float OL = 4.2f;   // 描边线宽（200 空间里约 2%）

    static final int RED = 0xFFEF5350, RED_D = 0xFFC62828, YELLOW = 0xFFFFCA28, YELLOW_L = 0xFFFFE082,
            BLUE = 0xFF42A5F5, BLUE_D = 0xFF1E88E5, NAVY = 0xFF3949AB, GREEN = 0xFF66BB6A, GREEN_D = 0xFF388E3C,
            PINK = 0xFFF48FB1, PINK_L = 0xFFFCE4EC, PURPLE = 0xFF9575CD, ORANGE = 0xFFFFA726, WOOD = 0xFFF5D6A8,
            BROWN = 0xFF8D6E63, BROWN_D = 0xFF5D4037, SILVER = 0xFFB0BEC5, GRAY_D = 0xFF455A64, WHITE = Color.WHITE,
            TEAL = 0xFF26A69A, TEAL_L = 0xFF80CBC4, TEAL_D = 0xFF00796B, GOLD = 0xFFFFC107, SKIN = 0xFFF9D3B4;

    static final Paint F = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint O = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint SH = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint TX = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint G = new Paint(Paint.ANTI_ALIAS_FLAG);   // 渐变
    static final RectF R = new RectF();
    static final Path P = new Path();
    static final Path FRAME = new Path();    // 场景图的圆角框
    private static final Path MOON = new Path();     // 月牙
    private static final Shader SKY_DAY, SKY_NIGHT;
    private static final String[] NUMS = {"0", "1", "2", "3", "4", "5", "6", "7", "8"};
    private static final HashSet<String> warned = new HashSet<String>();

    static {
        O.setColor(INK);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
        O.setStrokeJoin(Paint.Join.ROUND);
        O.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeJoin(Paint.Join.ROUND);
        SH.setStyle(Paint.Style.FILL);
        TX.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        TX.setTextAlign(Paint.Align.CENTER);
        G.setColor(WHITE);
        R.set(-92, -82, 92, 82);
        FRAME.addRoundRect(R, 22, 22, Path.Direction.CW);
        SKY_DAY = new LinearGradient(0, -82, 0, 50, 0xFF81D4FA, 0xFFFFE0B2, Shader.TileMode.CLAMP);
        SKY_NIGHT = new LinearGradient(0, -82, 0, 82, 0xFF1A237E, 0xFF3F51B5, Shader.TileMode.CLAMP);
        Path cut = new Path();
        MOON.addCircle(-8, -14, 46, Path.Direction.CW);
        cut.addCircle(16, -32, 40, Path.Direction.CW);
        MOON.op(cut, Path.Op.DIFFERENCE);
    }

    private Pics() { }

    /** 在中心 (cx, cy)、边长 size 的方框里画出这个词。 */
    static void draw(Canvas c, String key, float cx, float cy, float size) {
        if (key == null) key = "";
        c.save();
        c.translate(cx, cy);
        float k = size / 200f;
        c.scale(k, k);
        switch (key) {
            case "miss": miss(c); break;
            case "boy": boy(c); break;
            case "girl": girl(c); break;
            case "mr": mr(c); break;
            case "dad": dad(c); break;
            case "mum": mum(c); break;
            case "good_morning": goodMorning(c); break;
            case "good_night": goodNight(c); break;
            case "pencil": pencil(c); break;
            case "sharpener": sharpener(c); break;
            case "pencil_box": pencilBox(c); break;
            case "schoolbag": schoolbag(c); break;
            case "eraser": eraser(c); break;
            case "crayon": crayon(c); break;
            case "pen": pen(c); break;
            case "ruler": ruler(c); break;
            case "ball": ball(c); break;
            case "doll": doll(c); break;
            case "kite": kite(c); break;
            case "jigsaw": jigsaw(c); break;
            case "cat": cat(c); break;
            case "dog": dog(c); break;
            case "bike": bike(c); break;
            case "bus": bus(c); break;
            case "gift": gift(c); break;
            case "cute": cute(c); break;
            case "friend": friend(c); break;
            default:
                if (!PicsBody.draw(c, key) && !PicsFood.draw(c, key)) unknown(c, key);
                break;
        }
        c.restore();
    }

    /** 这个 key 有没有画好的图。 */
    static boolean has(String key) {
        if (key == null) return false;
        switch (key) {
            case "miss": case "boy": case "girl": case "mr": case "dad": case "mum": case "good_morning": case "good_night":
            case "pencil": case "sharpener": case "pencil_box": case "schoolbag": case "eraser": case "crayon": case "pen":
            case "ruler": case "ball": case "doll": case "kite": case "jigsaw": case "cat": case "dog": case "bike": case "bus":
            case "gift": case "cute": case "friend":
                return true;
            default:
                for (String k : PicsBody.KEYS) if (k.equals(key)) return true;
                for (String k : PicsFood.KEYS) if (k.equals(key)) return true;
                return false;
        }
    }

    /** Unit 1～3 的 key（Unit 4～6 的在 PicsBody.KEYS / PicsFood.KEYS）。 */
    static final String[] KEYS = {"miss", "boy", "girl", "mr", "dad", "mum", "good_morning", "good_night", "pencil", "sharpener",
            "pencil_box", "schoolbag", "eraser", "crayon", "pen", "ruler", "ball", "doll", "kite", "jigsaw", "cat", "dog", "bike",
            "bus", "gift", "cute", "friend"};

    /**
     * 预热：把每个 key 往一张丢弃的小 Bitmap 上画一次，让懒建的 Toon / Critter 都先建好、摆好姿势，
     * 顺带让各种 Path / Shader 第一次用的开销提前花掉。标题卡显示时调一次（UI 线程，约几十毫秒）；再调是空操作。
     */
    private static boolean warmed;

    static void warm() {
        if (warmed) return;
        warmed = true;
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        for (String k : KEYS) draw(c, k, 32, 32, 64);
        for (String k : PicsBody.KEYS) draw(c, k, 32, 32, 64);
        for (String k : PicsFood.KEYS) draw(c, k, 32, 32, 64);
        b.recycle();
    }

    // =====================================================================
    // 基础笔
    // =====================================================================
    static void oval(Canvas c, float l, float t, float r, float b, int col) {
        R.set(l, t, r, b);
        c.drawOval(R, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawOval(R, F);
        float w = r - l, h = b - t;
        if (w > 22 && h > 22) {
            SH.setColor(0x26140A1E);
            R.set(l + 1, t + 1, r - 1, b - 1);
            c.drawArc(R, 22, 136, false, SH);
            SH.setColor(0x5FFFFFFF);
            R.set(l + w * 0.2f, t + h * 0.14f, l + w * 0.45f, t + h * 0.3f);
            c.drawOval(R, SH);
        }
    }

    static void circ(Canvas c, float x, float y, float r, int col) { oval(c, x - r, y - r, x + r, y + r, col); }

    static void rr(Canvas c, float l, float t, float r, float b, float rad, int col) {
        R.set(l, t, r, b);
        c.drawRoundRect(R, rad, rad, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawRoundRect(R, rad, rad, F);
        float w = r - l, h = b - t;
        if (w > 22 && h > 22) {
            SH.setColor(0x22140A1E);
            R.set(l + 2, t + h * 0.62f, r - 2, b - 2);
            c.drawRoundRect(R, rad * 0.7f, rad * 0.7f, SH);
            SH.setColor(0x5AFFFFFF);
            R.set(l + w * 0.14f, t + h * 0.1f, l + w * 0.4f, t + Math.min(h * 0.2f, h * 0.1f + 10));
            c.drawRoundRect(R, 4, 4, SH);
        }
    }

    static void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int col) {
        P.reset();
        P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.close();
        fillP(c, col);
    }

    static void quad(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int col) {
        P.reset();
        P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.lineTo(x4, y4); P.close();
        fillP(c, col);
    }

    /** 把 P 描边 + 填色。 */
    static void fillP(Canvas c, int col) {
        c.drawPath(P, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawPath(P, F);
    }

    /** 只填色，不描边。 */
    static void fillOnly(Canvas c, int col) {
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawPath(P, F);
    }

    /** 粗线（圆头，带描边）。 */
    static void ln(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        O.setStyle(Paint.Style.STROKE);
        O.setStrokeWidth(w + OL * 1.6f);
        c.drawLine(x1, y1, x2, y2, O);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawLine(x1, y1, x2, y2, F);
        F.setStyle(Paint.Style.FILL);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
    }

    /** 把 P 当粗线画（带描边）。 */
    static void strokeP(Canvas c, float w, int col) {
        O.setStyle(Paint.Style.STROKE);
        O.setStrokeWidth(w + OL * 1.6f);
        c.drawPath(P, O);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
    }

    /** 只描一圈深色轮廓（不填色）。 */
    static void outline(Canvas c, Path p, float w) {
        O.setStyle(Paint.Style.STROKE);
        O.setStrokeWidth(w);
        c.drawPath(p, O);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
    }

    static void fo(Canvas c, float l, float t, float r, float b, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawOval(R, F);
    }

    static void fc(Canvas c, float x, float y, float r, int col) { fo(c, x - r, y - r, x + r, y + r, col); }

    static void fr(Canvas c, float l, float t, float r, float b, float rad, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawRoundRect(R, rad, rad, F);
    }

    static void thin(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawLine(x1, y1, x2, y2, F);
        F.setStyle(Paint.Style.FILL);
    }

    static void arc(Canvas c, float l, float t, float r, float b, float from, float sweep, float w, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawArc(R, from, sweep, false, F);
        F.setStyle(Paint.Style.FILL);
    }

    /** 高光小椭圆。 */
    static void shine(Canvas c, float l, float t, float r, float b) { fo(c, l, t, r, b, 0x80FFFFFF); }

    static void cheek(Canvas c, float x, float y, float r) { fo(c, x - r, y - r * 0.7f, x + r, y + r * 0.7f, 0x78FF7890); }

    static void starP(float x, float y, float r) {
        P.reset();
        for (int k = 0; k < 10; k++) {
            double a = Math.PI * k / 5 - Math.PI / 2;
            float rad = k % 2 == 0 ? r : r * 0.48f;
            float px = x + (float) Math.cos(a) * rad, py = y + (float) Math.sin(a) * rad;
            if (k == 0) P.moveTo(px, py); else P.lineTo(px, py);
        }
        P.close();
    }

    static void star(Canvas c, float x, float y, float r, int col) { starP(x, y, r); fillP(c, col); }

    static void heartP(float x, float y, float r) {
        P.reset();
        P.moveTo(x, y + r * 0.95f);
        P.cubicTo(x - r * 1.5f, y - r * 0.05f, x - r * 0.7f, y - r * 1.15f, x, y - r * 0.38f);
        P.cubicTo(x + r * 0.7f, y - r * 1.15f, x + r * 1.5f, y - r * 0.05f, x, y + r * 0.95f);
        P.close();
    }

    static void heart(Canvas c, float x, float y, float r, int col) {
        heartP(x, y, r);
        fillP(c, col);
        shine(c, x - r * 0.62f, y - r * 0.55f, x - r * 0.22f, y - r * 0.25f);
    }

    static void text(Canvas c, String s, float x, float y, float size, int col) {
        TX.setTextSize(size);
        TX.setColor(col);
        c.drawText(s, x, y, TX);
    }

    // =====================================================================
    // 人物（Toon）。坐标约定：脚底在 (x, y)，身高 h；toonSpace 进入 Toon 的设计坐标（头顶约 y=24，脚底 y=241，中线 x=100）
    // =====================================================================
    private static Toon tBoy, tGirl, tDad, tDadKid, tMum, tMumKid, tMr, tMiss, tFrB, tFrG;
    private static Critter kCat, kDog, kCute;

    /** 摆好姿势：跑 1 秒的 update（比最早的眨眼还早），之后不再 update，画面稳定、每帧不算动作。 */
    private static Toon settle(Toon t) {
        t.rebuild();
        t.snapFace();
        for (int i = 0; i < 20; i++) t.update(0.05f);
        return t;
    }

    private static Critter settle(Critter k) {
        k.rebuild();
        for (int i = 0; i < 20; i++) k.update(0.05f);
        return k;
    }

    private static void toonSpace(Canvas c, float x, float y, float h) {
        float k = h / 218f;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        c.translate(-100, -241);
    }

    /** 进入 Toon 头部的局部坐标（眼睛在 y=72，x=84/116；脸 61..139 × 32..100）。 */
    private static void headSpace(Canvas c, float x, float y, float h, float face) {
        toonSpace(c, x, y, h);
        c.translate(100, 110);
        c.scale(1.15f * (face < 0 ? -1 : 1), 1.15f);
        c.translate(-100, -100);
    }

    /** 长发：画在小人前面之前（会被头和身体挡住一部分），在头部局部坐标里。 */
    private static void longHairBack(Canvas c, int col) {
        P.reset();
        P.moveTo(100, 22);
        P.cubicTo(150, 22, 156, 60, 152, 96);
        P.cubicTo(150, 120, 158, 140, 150, 150);
        P.quadTo(138, 158, 128, 146);
        P.lineTo(72, 146);
        P.quadTo(62, 158, 50, 150);
        P.cubicTo(42, 140, 50, 120, 48, 96);
        P.cubicTo(44, 60, 50, 22, 100, 22);
        P.close();
        fillP(c, col);
        thin(c, 64, 110, 60, 140, 2.5f, Toon.light(col, 0.3f));
        thin(c, 136, 110, 140, 140, 2.5f, Toon.light(col, 0.3f));
    }

    private static void boy(Canvas c) {
        if (tBoy == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_SPIKY; t.hair = 0xFF5D3A1A;
            t.shirt = 0xFF42A5F5; t.pants = 0xFF3F4F8F; t.shorts = true; t.shoes = 0xFFFF8A3D;
            t.pose = Toon.WAVE; t.face = 1;
            tBoy = settle(t);
        }
        tBoy.draw(c, 0, 90, 168);
    }

    private static void girl(Canvas c) {
        if (tGirl == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_PIGTAIL; t.hair = 0xFF6B3A1F; t.tieColor = 0xFFFF4F8B;
            t.shirt = 0xFFFF8FB3; t.pants = 0xFFAB47BC; t.skirt = true; t.shoes = 0xFFE53970;
            t.pose = Toon.WAVE; t.face = -1;
            tGirl = settle(t);
        }
        tGirl.draw(c, 0, 90, 168);
    }

    /** 爸爸：大个子成年男人，八字胡，牵着一个小孩。 */
    private static void dad(Canvas c) {
        if (tDad == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_SHORT; t.hair = 0xFF3E2723;
            t.shirt = 0xFF43A047; t.pants = 0xFF37474F; t.shoes = 0xFF5D4037;
            t.pose = Toon.IDLE; t.face = 1;
            tDad = settle(t);
            Toon k = new Toon();
            k.hairStyle = Toon.HAIR_SHORT; k.hair = 0xFF3E2723;
            k.shirt = 0xFFFFCA28; k.pants = 0xFF1E88E5; k.shorts = true;
            k.pose = Toon.HAPPY; k.face = -1;
            tDadKid = settle(k);
        }
        tDad.draw(c, -26, 92, 186);
        mustache(c, -26, 92, 186);
        tDadKid.draw(c, 56, 92, 100);
    }

    private static void mustache(Canvas c, float x, float y, float h) {
        headSpace(c, x, y, h, 1);
        P.reset();
        P.moveTo(100, 84);
        P.cubicTo(92, 78, 80, 80, 76, 90);
        P.cubicTo(84, 88, 92, 92, 100, 88);
        P.cubicTo(108, 92, 116, 88, 124, 90);
        P.cubicTo(120, 80, 108, 78, 100, 84);
        P.close();
        c.drawPath(P, O);
        fillOnly(c, 0xFF3E2723);
        // 短胡茬下巴
        arc(c, 78, 70, 122, 104, 30, 120, 3, 0x553E2723);
        c.restore();
    }

    /** 妈妈：大个子成年女人，长发、连衣裙、项链，牵着一个小孩。 */
    private static void mum(Canvas c) {
        if (tMum == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_BOB; t.hair = 0xFF6D3B1E;
            t.shirt = 0xFFEC407A; t.pants = 0xFFEC407A; t.skirt = true; t.shoes = 0xFFAD1457;
            t.pose = Toon.IDLE; t.face = -1;
            tMum = settle(t);
            Toon k = new Toon();
            k.hairStyle = Toon.HAIR_BUNS; k.hair = 0xFF6D3B1E;
            k.shirt = 0xFF26C6DA; k.pants = 0xFF7E57C2; k.skirt = true;
            k.pose = Toon.HAPPY; k.face = 1;
            tMumKid = settle(k);
        }
        float x = 26, y = 92, h = 186;
        headSpace(c, x, y, h, -1);
        longHairBack(c, 0xFF6D3B1E);
        c.restore();
        tMum.draw(c, x, y, h);
        necklace(c, x, y, h);
        tMumKid.draw(c, -56, 92, 100);
    }

    private static void necklace(Canvas c, float x, float y, float h) {
        toonSpace(c, x, y, h);
        for (int i = 0; i < 7; i++) {
            float a = (float) Math.toRadians(20 + i * 23.3f);
            fc(c, 100 + (float) Math.cos(a) * 15, 108 + (float) Math.sin(a) * 14, 2.6f, WHITE);
        }
        c.restore();
    }

    /** 黑板：老师背后的教室标志。 */
    private static void blackboard(Canvas c, float l, float t, float r, float b) {
        rr(c, l - 7, t - 7, r + 7, b + 7, 6, 0xFFA1887F);
        R.set(l, t, r, b);
        F.setColor(0xFF2E7D5B);
        c.drawRect(R, F);
        fr(c, l + 6, t + 6, r - 6, t + 14, 3, 0x22FFFFFF);
        text(c, "ABC", l + (r - l) * 0.42f, t + (b - t) * 0.42f, 30, 0xEEFFFFFF);
        text(c, "1 2 3", l + (r - l) * 0.42f, t + (b - t) * 0.82f, 24, 0xCCFFF59D);
        rr(c, l + 10, b + 3, l + 30, b + 9, 2, WHITE);   // 粉笔
    }

    /** Mr：西装、领带、眼镜的男老师，站在黑板前。 */
    private static void mr(Canvas c) {
        if (tMr == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_SHORT; t.hair = 0xFF212121;
            t.shirt = 0xFF37474F; t.pants = 0xFF37474F; t.shoes = 0xFF212121;
            t.glasses = true;
            t.pose = Toon.IDLE; t.face = 1;
            tMr = settle(t);
        }
        blackboard(c, -92, -84, 6, -6);
        float x = 34, y = 92, h = 186;
        tMr.draw(c, x, y, h);
        // 白衬衫 V 领 + 红领带
        toonSpace(c, x, y, h);
        tri(c, 86, 106, 114, 106, 100, 134, WHITE);
        quad(c, 96, 108, 104, 108, 103, 116, 97, 116, 0xFFD32F2F);
        quad(c, 97, 115, 103, 115, 106, 146, 94, 146, 0xFFE53935);
        tri(c, 94, 145, 106, 145, 100, 152, 0xFFE53935);
        thin(c, 86, 106, 98, 140, 2.2f, 0xFF263238);
        thin(c, 114, 106, 102, 140, 2.2f, 0xFF263238);
        c.restore();
    }

    /** Miss：年轻女老师，长发、连衣裙，拿教鞭指着黑板。 */
    private static void miss(Canvas c) {
        if (tMiss == null) {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_BOB; t.hair = 0xFFE0A050;
            t.shirt = 0xFF9575CD; t.pants = 0xFF7E57C2; t.skirt = true; t.shoes = 0xFF5E35B1;
            t.pose = Toon.IDLE; t.mood = Toon.JOY; t.face = -1;
            t.holding = true; t.aim = 18;
            t.hand = new Toon.Hand() {
                @Override
                public void draw(Canvas cv, Paint p) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setColor(INK);
                    p.setStrokeWidth(9);
                    cv.drawLine(0, 0, 64, 0, p);
                    p.setColor(0xFFBCAAA4);
                    p.setStrokeWidth(4.5f);
                    cv.drawLine(0, 0, 64, 0, p);
                    p.setColor(0xFFFF5252);
                    p.setStrokeWidth(5.5f);
                    cv.drawPoint(64, 0, p);
                    p.setStyle(Paint.Style.FILL);
                }
            };
            tMiss = settle(t);
        }
        blackboard(c, -98, -84, -6, -6);
        float x = 46, y = 92, h = 186;
        headSpace(c, x, y, h, -1);
        longHairBack(c, 0xFFE0A050);
        c.restore();
        tMiss.draw(c, x, y, h);
    }

    /** friend：男孩和女孩手拉手，头顶一颗心。 */
    private static void friend(Canvas c) {
        if (tFrB == null) {
            Toon b = new Toon();
            b.hairStyle = Toon.HAIR_CURLY; b.hair = 0xFF3E2723; b.skin = 0xFFE0AC80;
            b.shirt = 0xFFFF7043; b.pants = 0xFF455A64; b.shorts = true;
            b.pose = Toon.WAVE; b.face = -1;
            tFrB = settle(b);
            Toon g = new Toon();
            g.hairStyle = Toon.HAIR_PONY; g.hair = 0xFFFFB74D;
            g.shirt = 0xFF66BB6A; g.pants = 0xFF26A69A; g.skirt = true; g.tieColor = 0xFFFFEB3B;
            g.pose = Toon.WAVE; g.face = 1;
            tFrG = settle(g);
        }
        tFrB.draw(c, -36, 92, 150);
        tFrG.draw(c, 36, 92, 150);
        // 拉着的两只手
        circ(c, -6, 30, 8, 0xFFE0AC80);
        circ(c, 6, 30, 8, 0xFFF9D3B4);
        heart(c, 0, -64, 20, 0xFFFF5277);
    }

    // =====================================================================
    // 小动物（Critter）
    // =====================================================================
    private static void cat(Canvas c) {
        if (kCat == null) { Critter k = Critter.cat(); k.pose = Toon.IDLE; kCat = settle(k); }
        kCat.draw(c, 0, 88, 168);
    }

    private static void dog(Canvas c) {
        if (kDog == null) { Critter k = Critter.dog(); k.pose = Toon.IDLE; kDog = settle(k); }
        kDog.draw(c, 0, 88, 168);
    }

    /** cute：白色小奶狗，粉色大心做背景，周围飘小心心。 */
    private static void cute(Canvas c) {
        if (kCute == null) {
            Critter k = Critter.dog();
            k.body = 0xFFFFFFFF; k.belly = 0xFFFFF0F5; k.inner = 0xFFB07A4A;
            k.pose = Toon.WAVE; k.mood = Toon.JOY;
            kCute = settle(k);
        }
        heartP(0, 0, 92);
        F.setStyle(Paint.Style.FILL);
        F.setColor(0xFFFFD6E4);
        c.drawPath(P, F);
        kCute.draw(c, 0, 82, 150);
        heart(c, -72, -58, 14, 0xFFFF4F81);
        heart(c, 74, -42, 11, 0xFFFF4F81);
        heart(c, 68, 40, 9, 0xFFFF80A8);
        star(c, -70, 26, 9, 0xFFFFEE58);
    }

    // =====================================================================
    // 时间（对话场景里也会用）
    // =====================================================================
    private static void sceneBegin(Canvas c, Shader sky) {
        outline(c, FRAME, OL * 2);
        c.save();
        c.clipPath(FRAME);
        G.setColor(WHITE);
        G.setShader(sky);
        R.set(-92, -82, 92, 82);
        c.drawRect(R, G);
        G.setShader(null);
    }

    private static void sceneEnd(Canvas c) {
        c.restore();
        outline(c, FRAME, OL * 1.2f);
    }

    /** Good morning：太阳从山后升起，天很亮。 */
    private static void goodMorning(Canvas c) {
        sceneBegin(c, SKY_DAY);
        // 光芒
        for (int i = 0; i < 9; i++) {
            float a = (float) Math.toRadians(180 + i * 22.5f);
            float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            ln(c, cs * 58, 30 + sn * 58, cs * 80, 30 + sn * 80, 8, 0xFFFFB300);
        }
        circ(c, 0, 30, 48, 0xFFFFD54F);
        // 笑脸
        fc(c, -16, 20, 5, INK);
        fc(c, 16, 20, 5, INK);
        fc(c, -14, 18, 1.8f, WHITE);
        fc(c, 18, 18, 1.8f, WHITE);
        arc(c, -14, 18, 14, 40, 20, 140, 4, INK);
        cheek(c, -28, 34, 7);
        cheek(c, 28, 34, 7);
        // 云
        fc(c, -60, -52, 14, WHITE);
        fc(c, -46, -58, 16, WHITE);
        fc(c, -32, -52, 12, WHITE);
        fr(c, -70, -54, -24, -40, 7, WHITE);
        // 小鸟
        arc(c, 44, -62, 58, -50, 200, 140, 3.5f, INK);
        arc(c, 56, -62, 70, -50, 200, 140, 3.5f, INK);
        // 山
        P.reset();
        P.moveTo(-100, 52);
        P.quadTo(-60, 20, -10, 50);
        P.quadTo(40, 24, 100, 46);
        P.lineTo(100, 100);
        P.lineTo(-100, 100);
        P.close();
        fillP(c, 0xFF7CCB6A);
        fo(c, -70, 54, -40, 62, 0x40FFFFFF);
        fc(c, 50, 72, 5, 0xFFFFEB3B);
        fc(c, -50, 80, 4, 0xFFFF8A80);
        sceneEnd(c);
    }

    /** Good night：深蓝夜空，睡着的弯月亮和星星。 */
    private static void goodNight(Canvas c) {
        sceneBegin(c, SKY_NIGHT);
        star(c, 50, -54, 10, 0xFFFFF59D);
        star(c, 72, -10, 7, 0xFFFFF59D);
        star(c, -66, -60, 6, 0xFFFFF59D);
        star(c, 30, 20, 6, 0xFFFFF59D);
        fc(c, -70, 10, 2.5f, 0xCCFFFFFF);
        fc(c, 60, 40, 2.5f, 0xCCFFFFFF);
        fc(c, 10, -70, 2, 0xCCFFFFFF);
        // 月牙
        c.drawPath(MOON, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(0xFFFFE57F);
        c.drawPath(MOON, F);
        shine(c, -44, -36, -34, -18);
        // 闭着的眼睛、微笑
        arc(c, -36, -6, -20, 6, 20, 140, 3.5f, INK);
        arc(c, -30, 8, -14, 22, 30, 120, 3.5f, INK);
        cheek(c, -40, 14, 6);
        // Zz
        text(c, "z", 4, -36, 22, WHITE);
        text(c, "Z", 22, -54, 30, WHITE);
        // 小山和房子
        P.reset();
        P.moveTo(-100, 64);
        P.quadTo(-40, 38, 20, 62);
        P.quadTo(60, 46, 100, 58);
        P.lineTo(100, 100);
        P.lineTo(-100, 100);
        P.close();
        fillP(c, 0xFF283593);
        rr(c, 40, 42, 74, 72, 3, 0xFF5C6BC0);
        tri(c, 34, 44, 57, 24, 80, 44, 0xFF3949AB);
        fr(c, 50, 50, 64, 62, 2, 0xFFFFEE58);
        sceneEnd(c);
    }

    // =====================================================================
    // 文具
    // =====================================================================
    private static void pencil(Canvas c) {
        c.save();
        c.rotate(-38);
        rr(c, -94, -16, -64, 16, 9, PINK);
        rr(c, -70, -17, -50, 17, 3, SILVER);
        thin(c, -64, -14, -64, 14, 2.5f, 0xFF78909C);
        thin(c, -57, -14, -57, 14, 2.5f, 0xFF78909C);
        rr(c, -52, -16, 52, 16, 2, YELLOW);
        fr(c, -50, -5, 50, 5, 0, 0xFFFFB300);
        fr(c, -48, -12, 46, -8, 2, 0x80FFFFFF);
        tri(c, 52, -16, 52, 16, 94, 0, WOOD);
        tri(c, 80, -6, 80, 6, 94, 0, GRAY_D);
        c.restore();
    }

    private static void sharpener(Canvas c) {
        // 削下来的木屑
        P.reset();
        P.moveTo(30, 78);
        P.quadTo(50, 60, 70, 74);
        P.quadTo(56, 92, 30, 78);
        P.close();
        fillP(c, WOOD);
        arc(c, 30, 66, 70, 90, 200, 140, 3, 0xFFFF7043);
        // 削笔刀
        rr(c, -36, -46, 86, 50, 16, BLUE);
        rr(c, -26, -46, 76, -24, 6, SILVER);
        fc(c, 25, -35, 4, 0xFF78909C);
        thin(c, 22, -35, 28, -35, 1.6f, 0xFF455A64);
        circ(c, 0, 12, 24, 0xFF1A237E);
        fc(c, 0, 12, 13, 0xFF0D1440);
        // 插着的小铅笔
        rr(c, -96, 1, -76, 23, 7, PINK);
        rr(c, -80, 0, -66, 24, 2, SILVER);
        rr(c, -68, 1, -16, 23, 2, GREEN);
        fr(c, -66, 8, -18, 15, 0, GREEN_D);
        tri(c, -16, 1, -16, 23, 4, 12, WOOD);
    }

    private static void pencilBox(Canvas c) {
        // 打开的盖子
        rr(c, -92, -82, 92, -16, 12, TEAL_L);
        star(c, -56, -50, 13, 0xFFFFEE58);
        circ(c, 46, -50, 13, 0xFFFF8A65);
        fr(c, -20, -56, 14, -44, 5, 0x99FFFFFF);
        // 盒身
        rr(c, -92, -12, 92, 72, 12, TEAL);
        fr(c, -80, -2, 80, 58, 8, TEAL_D);
        // 里面的东西
        c.save();
        c.translate(0, 0);
        rr(c, -70, 4, 46, 18, 2, RED);
        tri(c, 46, 4, 46, 18, 66, 11, WOOD);
        tri(c, 59, 8, 59, 14, 66, 11, GRAY_D);
        rr(c, -70, 24, 30, 38, 2, BLUE);
        tri(c, 30, 24, 30, 38, 50, 31, WOOD);
        tri(c, 43, 28, 43, 34, 50, 31, GRAY_D);
        rr(c, -72, 42, -30, 54, 2, YELLOW_L);
        rr(c, 40, 40, 72, 54, 4, PINK);
        c.restore();
        // 前沿
        fr(c, -92, 60, 92, 72, 6, 0x33000000);
    }

    private static void schoolbag(Canvas c) {
        // 提手
        P.reset();
        P.moveTo(-24, -60);
        P.cubicTo(-24, -92, 24, -92, 24, -60);
        strokeP(c, 9, 0xFFB71C1C);
        // 两侧肩带
        rr(c, -82, -40, -60, 60, 10, 0xFFB71C1C);
        rr(c, 60, -40, 82, 60, 10, 0xFFB71C1C);
        rr(c, -66, -64, 66, 88, 34, RED);
        // 盖子
        P.reset();
        P.moveTo(-66, -26);
        P.cubicTo(-66, -70, 66, -70, 66, -26);
        P.lineTo(66, 4);
        P.quadTo(66, 18, 50, 18);
        P.lineTo(-50, 18);
        P.quadTo(-66, 18, -66, 4);
        P.close();
        fillP(c, 0xFFE53935);
        shine(c, -44, -50, -14, -38);
        rr(c, -11, 6, 11, 28, 5, YELLOW);
        // 前面的小口袋
        rr(c, -42, 38, 42, 78, 14, 0xFFFF7043);
        thin(c, -30, 50, 30, 50, 3, 0x66FFFFFF);
        star(c, 0, 62, 9, 0xFFFFEE58);
    }

    private static void eraser(Canvas c) {
        // 擦出来的屑
        fo(c, -70, 62, -56, 70, 0xFFF8BBD0);
        fo(c, -48, 70, -38, 77, 0xFFF8BBD0);
        fo(c, -84, 74, -74, 80, 0xFFF8BBD0);
        c.save();
        c.rotate(-16);
        rr(c, -80, -36, 74, 36, 14, 0xFFFFC1D6);
        fr(c, -76, -32, -40, -24, 4, 0x80FFFFFF);
        // 纸套
        rr(c, -12, -40, 78, 40, 6, BLUE);
        fr(c, -12, -12, 78, 12, 0, BLUE_D);
        star(c, 33, 0, 14, 0xFFFFEE58);
        fr(c, -4, -34, 40, -28, 3, 0x66FFFFFF);
        c.restore();
    }

    private static void crayonOne(Canvas c, float rot, int col) {
        c.save();
        c.rotate(rot, 0, 84);
        int dk = Toon.dark(col, 0.78f);
        quad(c, -13, -40, 13, -40, 7, -70, -7, -70, col);   // 蜡笔头
        fo(c, -7, -74, 7, -66, col);
        rr(c, -16, -42, 16, 84, 5, col);
        fr(c, -14, -34, 14, -28, 0, dk);
        fr(c, -14, 72, 14, 78, 0, dk);
        // 纸套上的波浪
        P.reset();
        P.moveTo(-14, 26);
        P.quadTo(-7, 18, 0, 26);
        P.quadTo(7, 34, 14, 26);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(3);
        F.setColor(0x99FFFFFF);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        fr(c, -11, -24, -5, 64, 3, 0x55FFFFFF);
        c.restore();
    }

    private static void crayon(Canvas c) {
        crayonOne(c, -26, 0xFF42A5F5);
        crayonOne(c, 26, 0xFFFFCA28);
        crayonOne(c, 0, 0xFFEF5350);
    }

    private static void pen(Canvas c) {
        // 写出来的墨水线
        P.reset();
        P.moveTo(30, 82);
        P.cubicTo(44, 64, 54, 92, 66, 76);
        P.cubicTo(74, 66, 80, 86, 92, 74);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(4);
        F.setColor(0xFF1E3A8A);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        c.save();
        c.rotate(-40);
        // 笔尖
        P.reset();
        P.moveTo(52, -12);
        P.quadTo(80, -10, 96, 0);
        P.quadTo(80, 10, 52, 12);
        P.close();
        fillP(c, GOLD);
        thin(c, 62, 0, 92, 0, 2.2f, INK);
        fc(c, 62, 0, 3, INK);
        rr(c, 34, -13, 56, 13, 4, 0xFF263238);
        rr(c, -60, -17, 38, 17, 15, NAVY);
        fr(c, -56, -12, 30, -7, 3, 0x66FFFFFF);
        rr(c, -96, -17, -54, 17, 12, 0xFF283593);
        rr(c, -58, -18, -50, 18, 2, GOLD);
        rr(c, -92, -26, -60, -17, 4, GOLD);
        c.restore();
    }

    private static void ruler(Canvas c) {
        c.save();
        c.rotate(-22);
        rr(c, -96, -26, 96, 26, 5, 0xFFFFE082);
        fr(c, -92, -22, 92, -16, 3, 0x80FFFFFF);
        for (int i = 0; i <= 18; i++) {
            float x = -86 + i * 9.55f;
            float len = i % 2 == 0 ? 16 : 9;
            thin(c, x, -26, x, -26 + len, 2.4f, INK);
            if (i % 2 == 0 && i / 2 < NUMS.length) text(c, NUMS[i / 2], x, 14, 15, 0xFF6D4C41);
        }
        c.restore();
    }

    // =====================================================================
    // 玩具
    // =====================================================================
    private static void ball(Canvas c) {
        R.set(-80, -80, 80, 80);
        c.drawOval(R, O);
        fc(c, 0, 0, 80, RED);
        fo(c, -54, -80, 54, 80, YELLOW);
        fo(c, -24, -80, 24, 80, BLUE);
        // 赤道一圈白线
        P.reset();
        P.moveTo(-80, 0);
        P.quadTo(0, 30, 80, 0);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(9);
        F.setColor(WHITE);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        SH.setColor(0x30140A1E);
        R.set(-79, -79, 79, 79);
        c.drawArc(R, 10, 160, false, SH);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(OL * 1.4f);
        F.setColor(INK);
        c.drawOval(R, F);
        F.setStyle(Paint.Style.FILL);
        shine(c, -50, -56, -20, -36);
    }

    /** doll：布娃娃（纽扣眼睛、缝线嘴、毛线辫子），坐着，一看就是玩具。 */
    private static void doll(Canvas c) {
        int hair = 0xFFFF7043, dress = 0xFF5C6BC0;
        // 腿（条纹袜）+ 鞋
        ln(c, -18, 50, -42, 82, 15, WHITE);
        ln(c, 18, 50, 42, 82, 15, WHITE);
        thin(c, -26, 62, -34, 58, 4, RED);
        thin(c, -32, 72, -42, 66, 4, RED);
        thin(c, 26, 62, 34, 58, 4, RED);
        thin(c, 32, 72, 42, 66, 4, RED);
        circ(c, -46, 86, 11, RED_D);
        circ(c, 46, 86, 11, RED_D);
        // 手臂（软软垂着）
        ln(c, -28, 0, -58, 34, 13, SKIN);
        ln(c, 28, 0, 58, 34, 13, SKIN);
        // 裙子
        P.reset();
        P.moveTo(-26, -8);
        P.lineTo(26, -8);
        P.lineTo(52, 62);
        P.quadTo(0, 74, -52, 62);
        P.close();
        fillP(c, dress);
        // 补丁 + 缝线
        rr(c, 14, 30, 34, 48, 3, 0xFFFFD54F);
        for (int i = 0; i < 6; i++) thin(c, -40 + i * 16, 64 - (i == 0 || i == 5 ? 2 : 0) - 0, -32 + i * 16, 66, 2.4f, WHITE);
        tri(c, -16, -8, 16, -8, 0, 8, WHITE);
        // 辫子
        ln(c, -44, -52, -66, -12, 10, hair);
        ln(c, 44, -52, 66, -12, 10, hair);
        circ(c, -52, -36, 7, 0xFFFFEB3B);
        circ(c, 52, -36, 7, 0xFFFFEB3B);
        // 头
        circ(c, 0, -46, 40, SKIN);
        // 毛线刘海：一排小圈
        for (int i = 0; i < 7; i++) {
            float a = (float) Math.toRadians(200 + i * 23.3f);
            circ(c, (float) Math.cos(a) * 36, -46 + (float) Math.sin(a) * 34, 11, hair);
        }
        // 纽扣眼睛
        button(c, -15, -44);
        button(c, 15, -44);
        cheek(c, -24, -30, 7);
        cheek(c, 24, -30, 7);
        // 缝线嘴（叉叉线）
        arc(c, -12, -38, 12, -22, 30, 120, 3, INK);
        thin(c, -6, -26, -8, -21, 2, INK);
        thin(c, 0, -24, 0, -19, 2, INK);
        thin(c, 6, -26, 8, -21, 2, INK);
    }

    private static void button(Canvas c, float x, float y) {
        fc(c, x, y, 8, INK);
        fc(c, x, y, 6, 0xFF263238);
        fc(c, x - 2.4f, y - 2.4f, 1.5f, 0xFFB0BEC5);
        fc(c, x + 2.4f, y - 2.4f, 1.5f, 0xFFB0BEC5);
        fc(c, x - 2.4f, y + 2.4f, 1.5f, 0xFFB0BEC5);
        fc(c, x + 2.4f, y + 2.4f, 1.5f, 0xFFB0BEC5);
    }

    private static void kite(Canvas c) {
        // 线
        thin(c, 4, -18, -88, 94, 2.5f, INK);
        c.save();
        c.translate(10, -10);
        c.rotate(14);
        float t = -80, b = 56, l = -54, r = 54, m = -22;
        // 尾巴
        P.reset();
        P.moveTo(0, b);
        P.cubicTo(20, b + 20, -10, b + 34, 14, b + 48);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(3);
        F.setColor(INK);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        bow(c, 8, b + 16, 0xFFFFEB3B);
        bow(c, 6, b + 34, 0xFF42A5F5);
        P.reset();
        P.moveTo(0, t); P.lineTo(r, m); P.lineTo(0, b); P.lineTo(l, m); P.close();
        c.drawPath(P, O);
        quadNoOl(c, 0, t, r, m, 0, m, RED);
        quadNoOl(c, 0, t, l, m, 0, m, YELLOW);
        quadNoOl(c, 0, b, r, m, 0, m, BLUE);
        quadNoOl(c, 0, b, l, m, 0, m, GREEN);
        thin(c, 0, t + 4, 0, b - 4, 3, BROWN_D);
        thin(c, l + 4, m, r - 4, m, 3, BROWN_D);
        shine(c, -12, -60, -4, -42);
        c.restore();
    }

    private static void quadNoOl(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int col) {
        P.reset();
        P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.close();
        fillOnly(c, col);
    }

    private static void bow(Canvas c, float x, float y, int col) {
        tri(c, x, y, x - 13, y - 8, x - 13, y + 8, col);
        tri(c, x, y, x + 13, y - 8, x + 13, y + 8, col);
    }

    // ---- 拼图 ----
    /** 一条边：从 (x0,y0) 到 (x1,y1)，tab = 1 向外凸、-1 向里凹、0 平。顺时针走时“外”是 (dy, -dx)。 */
    private static void edge(float x0, float y0, float x1, float y1, int tab) {
        if (tab == 0) { P.lineTo(x1, y1); return; }
        float ux = x1 - x0, uy = y1 - y0, nx = uy * tab, ny = -ux * tab;
        P.lineTo(x0 + ux * 0.36f, y0 + uy * 0.36f);
        P.cubicTo(x0 + ux * 0.40f + nx * 0.08f, y0 + uy * 0.40f + ny * 0.08f,
                x0 + ux * 0.26f + nx * 0.26f, y0 + uy * 0.26f + ny * 0.26f,
                x0 + ux * 0.5f + nx * 0.27f, y0 + uy * 0.5f + ny * 0.27f);
        P.cubicTo(x0 + ux * 0.74f + nx * 0.26f, y0 + uy * 0.74f + ny * 0.26f,
                x0 + ux * 0.60f + nx * 0.08f, y0 + uy * 0.60f + ny * 0.08f,
                x0 + ux * 0.64f, y0 + uy * 0.64f);
        P.lineTo(x1, y1);
    }

    private static void piece(Canvas c, float l, float t, float s, int top, int right, int bottom, int left, int col) {
        P.reset();
        P.moveTo(l, t);
        edge(l, t, l + s, t, top);
        edge(l + s, t, l + s, t + s, right);
        edge(l + s, t + s, l, t + s, bottom);
        edge(l, t + s, l, t, left);
        P.close();
        fillP(c, col);
        SH.setColor(0x22140A1E);
        R.set(l + 4, t + s * 0.6f, l + s - 4, t + s - 4);
        c.drawRoundRect(R, 6, 6, SH);
        shine(c, l + s * 0.16f, t + s * 0.14f, l + s * 0.42f, t + s * 0.28f);
    }

    private static void jigsaw(Canvas c) {
        float s = 66;
        piece(c, -s - 4, 6, s, -1, -1, 0, 0, YELLOW);      // 左下
        piece(c, 4, 6, s, 1, 0, 0, 1, GREEN);              // 右下
        piece(c, -s - 4, -s - 2, s, 0, 1, 1, 0, RED);       // 左上
        // 右上这块拿起来了，歪一点
        c.save();
        c.translate(14, -14);
        c.rotate(12, s / 2, -s / 2);
        piece(c, 4, -s - 2, s, 0, 0, -1, -1, BLUE);
        c.restore();
    }

    // =====================================================================
    // 交通工具、礼物
    // =====================================================================
    private static void wheel(Canvas c, float x, float y, float r) {
        circ(c, x, y, r, 0xFF37474F);
        fc(c, x, y, r * 0.74f, 0xFFECEFF1);
        for (int i = 0; i < 6; i++) {
            float a = (float) (i * Math.PI / 6);
            float cs = (float) Math.cos(a) * r * 0.72f, sn = (float) Math.sin(a) * r * 0.72f;
            thin(c, x - cs, y - sn, x + cs, y + sn, 2, 0xFF90A4AE);
        }
        circ(c, x, y, r * 0.18f, SILVER);
    }

    private static void bike(Canvas c) {
        wheel(c, -56, 42, 38);
        wheel(c, 56, 42, 38);
        int fr = 0xFFE53935;
        ln(c, -56, 42, -6, 42, 6, fr);      // 后下叉
        ln(c, -56, 42, -20, -18, 6, fr);    // 后上叉
        ln(c, -6, 42, -22, -26, 7, fr);     // 立管
        ln(c, -20, -18, 38, -18, 7, fr);    // 上管
        ln(c, -6, 42, 38, -18, 7, fr);      // 下管
        ln(c, 38, -18, 56, 42, 6, fr);      // 前叉
        ln(c, 36, -18, 30, -46, 6, 0xFF607D8B);
        ln(c, 20, -46, 44, -52, 6, 0xFF607D8B);
        ln(c, 40, -51, 50, -54, 8, 0xFF263238);
        // 车座
        P.reset();
        P.moveTo(-42, -32);
        P.quadTo(-26, -42, -6, -32);
        P.quadTo(-20, -24, -42, -32);
        P.close();
        fillP(c, 0xFF263238);
        // 脚蹬
        circ(c, -6, 42, 10, SILVER);
        ln(c, -6, 42, 6, 56, 4, 0xFF607D8B);
        rr(c, 0, 54, 14, 60, 2, 0xFF263238);
        // 车筐
        rr(c, 46, -40, 82, -16, 4, 0xFFFFCC80);
        thin(c, 52, -36, 52, -20, 2, BROWN);
        thin(c, 64, -36, 64, -20, 2, BROWN);
        thin(c, 76, -36, 76, -20, 2, BROWN);
    }

    private static void bus(Canvas c) {
        rr(c, -96, -64, 96, 50, 18, 0xFFFFB300);
        fr(c, -96, 12, 96, 22, 0, RED);
        // 车窗
        for (int i = 0; i < 3; i++) {
            float x = -84 + i * 32;
            rr(c, x, -50, x + 26, -14, 6, 0xFFB3E5FC);
            shine(c, x + 4, -46, x + 12, -38);
        }
        // 前挡风玻璃 + 门
        rr(c, 54, -50, 86, -4, 8, 0xFFB3E5FC);
        rr(c, 16, -50, 46, 40, 4, 0xFF81D4FA);
        thin(c, 31, -46, 31, 36, 2.5f, 0xFF0288D1);
        // 车灯、保险杠
        circ(c, 86, 30, 7, 0xFFFFF59D);
        rr(c, -98, 44, 98, 54, 5, 0xFF607D8B);
        wheel(c, -54, 54, 22);
        wheel(c, 50, 54, 22);
    }

    private static void gift(Canvas c) {
        rr(c, -72, -24, 72, 84, 8, RED);
        fc(c, -46, 10, 6, 0x55FFFFFF);
        fc(c, 46, 50, 6, 0x55FFFFFF);
        fc(c, -40, 60, 5, 0x55FFFFFF);
        fc(c, 44, 0, 5, 0x55FFFFFF);
        rr(c, -84, -46, 84, -16, 8, 0xFFE53935);
        rr(c, -13, -24, 13, 84, 2, YELLOW);
        rr(c, -14, -46, 14, -16, 2, YELLOW);
        // 蝴蝶结
        c.save();
        c.rotate(-24, -4, -52);
        oval(c, -50, -70, -4, -44, YELLOW);
        c.restore();
        c.save();
        c.rotate(24, 4, -52);
        oval(c, 4, -70, 50, -44, YELLOW);
        c.restore();
        tri(c, -6, -48, -26, -20, -12, -20, 0xFFFFB300);
        tri(c, 6, -48, 26, -20, 12, -20, 0xFFFFB300);
        circ(c, 0, -52, 11, 0xFFFFB300);
    }

    // =====================================================================
    private static void unknown(Canvas c, String key) {
        if (!warned.contains(key)) { warned.add(key); Log.w(TAG, "no picture for key: " + key); }
        rr(c, -70, -82, 70, 82, 18, 0xFFECEFF1);
        text(c, "?", 0, 40, 120, 0xFF90A4AE);
    }
}
