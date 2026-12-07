package com.jack.tvvehicle;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 19 种交通工具的画法。统一风格：深色描边 + 上亮下暗的明暗 + 一小块白色高光。
 * 本地坐标：中心在 (0,0)，宽约 200，地面在 y = +62；一切都按 Q 版画。
 */
final class Veh {
    private static final float OW = 3.4f;   // 描边半宽
    private static final int OUT = Toon.OUTLINE;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Path clip = new Path();
    private float t;   // 动画时间
    /** 手绘插画素材；有图时交通工具和调度车用图画，没有时走下面的代码画法。 */
    Pics pics;

    Veh() {
        ol.setColor(OUT);
        ol.setStyle(Paint.Style.FILL_AND_STROKE);
        ol.setStrokeWidth(OW * 2);
        ol.setStrokeJoin(Paint.Join.ROUND);
        ol.setStrokeCap(Paint.Cap.ROUND);
    }

    /** 以 (cx, cy) 为中心、宽度 size（屏幕像素）画第 id 种；time 是动画秒数。 */
    void draw(Canvas c, int id, float cx, float cy, float size, float time) {
        t = time;
        float k = size / 200f;
        c.save();
        c.translate(cx, cy);
        c.scale(k, k);
        drawLocal(c, id);
        c.restore();
    }

    /** 已经 translate/scale 好之后直接画（调度车上用）。 */
    void drawLocal(Canvas c, int id) {
        if (pics != null && pics.vehicle(c, id, t)) return;
        switch (id) {
            case Quiz.CAR: car(c, 0xFFEF5350, false); break;
            case Quiz.POLICE: car(c, 0xFF42A5F5, true); break;
            case Quiz.AMBULANCE: ambulance(c); break;
            case Quiz.FIRE: fire(c); break;
            case Quiz.EXCAVATOR: excavator(c); break;
            case Quiz.TRACTOR: tractor(c); break;
            case Quiz.BUS: bus(c); break;
            case Quiz.BIKE: bike(c); break;
            case Quiz.TRAIN: train(c); break;
            case Quiz.METRO: metro(c); break;
            case Quiz.TRUCK: truck(c); break;
            case Quiz.PLANE: plane(c); break;
            case Quiz.HELI: heli(c); break;
            case Quiz.ROCKET: rocket(c); break;
            case Quiz.BALLOON: balloon(c); break;
            case Quiz.SHIP: ship(c); break;
            case Quiz.SAILBOAT: sailboat(c); break;
            case Quiz.SUB: sub(c); break;
            default: boat(c); break;
        }
    }

    // ------------------------------------------------------------------ 小工具

    /** 圆角块：描边 → 暗色底 → 亮色上部 → 高光条。 */
    void box(Canvas c, float l, float tp, float r, float b, float rad, int color) {
        rf.set(l, tp, r, b);
        c.drawRoundRect(rf, rad, rad, ol);
        fill.setColor(Toon.dark(color, 0.78f));
        c.drawRoundRect(rf, rad, rad, fill);
        rf.set(l, tp, r, b - (b - tp) * 0.2f);
        fill.setColor(color);
        c.drawRoundRect(rf, rad, rad, fill);
        if (b - tp > 14 && r - l > 18) {
            fill.setColor(Color.argb(85, 255, 255, 255));
            rf.set(l + Math.min(rad, 10) * 0.7f, tp + 3, r - Math.min(rad, 10) * 0.7f, tp + 3 + Math.min(6, (b - tp) * 0.14f));
            c.drawRoundRect(rf, 3, 3, fill);
        }
    }

    void plain(Canvas c, float l, float tp, float r, float b, int color) {
        rf.set(l, tp, r, b);
        fill.setColor(color);
        c.drawRect(rf, fill);
    }

    void circ(Canvas c, float x, float y, float r, int color) {
        c.drawCircle(x, y, r, ol);
        fill.setColor(Toon.dark(color, 0.78f));
        c.drawCircle(x, y, r, fill);
        fill.setColor(color);
        c.drawCircle(x, y - r * 0.12f, r * 0.84f, fill);
        if (r > 6) {
            fill.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(x - r * 0.32f, y - r * 0.36f, r * 0.2f, fill);
        }
    }

    /** 描边多边形（pts 是 x,y,x,y...）。 */
    void poly(Canvas c, int color, float... pts) {
        path.reset();
        path.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) path.lineTo(pts[i], pts[i + 1]);
        path.close();
        shape(c, color);
    }

    /** 用 path 里的轮廓：描边、填色、下部压暗。 */
    void shape(Canvas c, int color) {
        c.drawPath(path, ol);
        fill.setColor(color);
        c.drawPath(path, fill);
        path.computeBounds(rf, true);
        c.save();
        c.clipPath(path);
        fill.setColor(Color.argb(55, 30, 20, 50));
        c.drawRect(rf.left - 2, rf.top + (rf.bottom - rf.top) * 0.78f, rf.right + 2, rf.bottom + 2, fill);
        c.restore();
    }

    void line(Canvas c, float x1, float y1, float x2, float y2, float w, int color) {
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeCap(Paint.Cap.ROUND);
        fill.setStrokeWidth(w + OW * 2);
        fill.setColor(OUT);
        c.drawLine(x1, y1, x2, y2, fill);
        fill.setStrokeWidth(w);
        fill.setColor(color);
        c.drawLine(x1, y1, x2, y2, fill);
        fill.setStyle(Paint.Style.FILL);
    }

    void thin(Canvas c, float x1, float y1, float x2, float y2, float w, int color) {
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeCap(Paint.Cap.ROUND);
        fill.setStrokeWidth(w);
        fill.setColor(color);
        c.drawLine(x1, y1, x2, y2, fill);
        fill.setStyle(Paint.Style.FILL);
    }

    void win(Canvas c, float l, float tp, float r, float b) {
        rf.set(l, tp, r, b);
        c.drawRoundRect(rf, 5, 5, ol);
        fill.setColor(0xFF81D4FA);
        c.drawRoundRect(rf, 5, 5, fill);
        fill.setColor(0xFFB3E5FC);
        rf.set(l, tp, r, tp + (b - tp) * 0.45f);
        c.drawRoundRect(rf, 5, 5, fill);
        fill.setColor(Color.argb(150, 255, 255, 255));
        thin(c, l + (r - l) * 0.28f, b - 3, l + (r - l) * 0.5f, tp + 3, 3, Color.argb(150, 255, 255, 255));
    }

    void wheel(Canvas c, float x, float y, float r) {
        c.drawCircle(x, y, r, ol);
        fill.setColor(0xFF37474F);
        c.drawCircle(x, y, r, fill);
        fill.setColor(0xFFB0BEC5);
        c.drawCircle(x, y, r * 0.52f, fill);
        float a = t * 8;
        for (int i = 0; i < 3; i++) {
            float an = a + i * 2.0944f;
            thin(c, x, y, x + (float) Math.cos(an) * r * 0.46f, y + (float) Math.sin(an) * r * 0.46f, Math.max(2, r * 0.13f), 0xFF78909C);
        }
        fill.setColor(0xFF607D8B);
        c.drawCircle(x, y, r * 0.14f, fill);
        fill.setColor(Color.argb(80, 255, 255, 255));
        c.drawCircle(x - r * 0.36f, y - r * 0.4f, r * 0.14f, fill);
    }

    private boolean flash() { return ((int) (t * 5)) % 2 == 0; }

    // ------------------------------------------------------------------ 陆地

    private void car(Canvas c, int color, boolean police) {
        box(c, -46, -44, 52, 6, 17, Toon.dark(color, 0.9f));
        win(c, -34, -36, -4, -8);
        win(c, 4, -36, 40, -8);
        box(c, -90, -8, 90, 46, 19, color);
        if (police) {
            box(c, -42, 0, 42, 40, 9, 0xFFF5F5F5);
            circ(c, 0, 20, 10, 0xFFFFCA28);
            box(c, -18, -56, 18, -44, 5, flash() ? 0xFFE53935 : 0xFF1E88E5);
            plain(c, 0, -53, 18, -47, flash() ? 0xFF1E88E5 : 0xFFE53935);
        } else {
            fill.setColor(Color.argb(70, 255, 255, 255));
            thin(c, -60, 14, 60, 14, 4, Color.argb(70, 255, 255, 255));
        }
        circ(c, 82, 16, 7, 0xFFFFF176);
        circ(c, -83, 16, 6, 0xFFFF8A65);
        wheel(c, -52, 44, 18);
        wheel(c, 54, 44, 18);
    }

    private void ambulance(Canvas c) {
        box(c, -92, -38, 50, 46, 12, 0xFFFAFAFA);
        box(c, 46, -14, 92, 46, 13, 0xFFFAFAFA);
        plain(c, -90, 12, 90, 22, 0xFFEF5350);
        win(c, 56, -6, 84, 18);
        box(c, -42, -22, -10, -8, 3, 0xFFE53935);
        box(c, -33, -31, -19, 1, 3, 0xFFE53935);
        box(c, -8, -50, 14, -38, 5, flash() ? 0xFFE53935 : 0xFF1E88E5);
        circ(c, 86, 24, 6, 0xFFFFF176);
        wheel(c, -54, 44, 18);
        wheel(c, 58, 44, 18);
    }

    private void fire(Canvas c) {
        box(c, -94, -16, 42, 46, 8, 0xFFE53935);
        box(c, 40, -36, 94, 46, 13, 0xFFE53935);
        plain(c, -92, 20, 40, 28, 0xFFFFF3E0);
        win(c, 52, -28, 86, 0);
        box(c, -88, -32, 34, -18, 4, 0xFFCFD8DC);
        for (int i = 0; i < 9; i++) thin(c, -80 + i * 14, -31, -80 + i * 14, -19, 3, OUT);
        circ(c, -62, 4, 12, 0xFFFFD54F);
        circ(c, -62, 4, 5, 0xFFE53935);
        box(c, 58, -46, 80, -36, 4, flash() ? 0xFF1E88E5 : 0xFFE53935);
        circ(c, 88, 24, 6, 0xFFFFF176);
        wheel(c, -64, 44, 18);
        wheel(c, -6, 44, 18);
        wheel(c, 66, 44, 18);
    }

    private void excavator(Canvas c) {
        box(c, -84, 32, 62, 64, 16, 0xFF455A64);
        circ(c, -62, 48, 10, 0xFF90A4AE);
        circ(c, -10, 48, 10, 0xFF90A4AE);
        circ(c, 42, 48, 10, 0xFF90A4AE);
        box(c, -74, 20, 52, 36, 6, 0xFF616161);
        box(c, -70, -26, 8, 24, 10, 0xFFFFCA28);
        win(c, -56, -18, -6, 8);
        box(c, -80, -4, -60, 22, 5, 0xFFF9A825);
        float sw = 3 * (float) Math.sin(t * 2);
        line(c, -2, -4 + sw * 0.2f, 34, -42, 6, 0xFFB0BEC5);
        line(c, 2, -12, 52, -54, 15, 0xFFFFCA28);
        line(c, 52, -54, 90, 4 + sw, 13, 0xFFFFB300);
        circ(c, 2, -12, 8, 0xFFFF8F00);
        circ(c, 52, -54, 8, 0xFFFF8F00);
        poly(c, 0xFF90A4AE, 80, 0 + sw, 102, 8 + sw, 98, 32 + sw, 74, 30 + sw);
    }

    private void tractor(Canvas c) {
        box(c, -34, 8, 74, 36, 6, 0xFF388E3C);
        box(c, 6, -10, 94, 36, 13, 0xFF66BB6A);
        for (int i = 0; i < 4; i++) thin(c, 78, 4 + i * 7, 90, 4 + i * 7, 2.5f, 0xFF2E7D32);
        box(c, -70, -58, 6, 14, 10, 0xFF43A047);
        win(c, -58, -50, -4, -6);
        box(c, -74, -64, 10, -54, 4, 0xFF2E7D32);
        line(c, 66, -8, 66, -40, 7, 0xFF78909C);
        wheel(c, -42, 28, 34);
        wheel(c, 66, 44, 18);
    }

    private void bus(Canvas c) {
        box(c, -94, -44, 94, 48, 17, 0xFFFFB74D);
        for (int i = 0; i < 4; i++) win(c, -84 + i * 34, -34, -56 + i * 34, -6);
        box(c, 58, -34, 86, 40, 5, 0xFF81D4FA);
        thin(c, 72, -32, 72, 38, 3, OUT);
        plain(c, -92, 16, 92, 24, 0xFFFFF3E0);
        circ(c, 88, 26, 6, 0xFFFFF176);
        wheel(c, -54, 46, 17);
        wheel(c, 50, 46, 17);
    }

    private void bike(Canvas c) {
        float rot = t * 3;
        for (int w = 0; w < 2; w++) {
            float x = w == 0 ? -54 : 54;
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(13);
            fill.setColor(OUT);
            c.drawCircle(x, 34, 27, fill);
            fill.setStrokeWidth(6);
            fill.setColor(0xFF455A64);
            c.drawCircle(x, 34, 27, fill);
            fill.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                float an = rot + i * 0.785f;
                thin(c, x - (float) Math.cos(an) * 24, 34 - (float) Math.sin(an) * 24,
                        x + (float) Math.cos(an) * 24, 34 + (float) Math.sin(an) * 24, 1.8f, 0xFFCFD8DC);
            }
        }
        int col = 0xFFEF5350;
        line(c, -54, 34, -12, 36, 7, col);
        line(c, -54, 34, -24, -14, 7, col);
        line(c, -12, 36, -24, -14, 7, col);
        line(c, -24, -14, 32, -14, 7, col);
        line(c, -12, 36, 32, -14, 7, col);
        line(c, 32, -14, 54, 34, 7, 0xFF90A4AE);
        line(c, 32, -14, 28, -32, 6, 0xFF90A4AE);
        line(c, 20, -36, 44, -32, 7, 0xFF37474F);
        line(c, -36, -22, -12, -22, 9, 0xFF37474F);
        circ(c, -12, 36, 9, 0xFFB0BEC5);
        float pa = rot * 1.5f;
        line(c, -12 + (float) Math.cos(pa) * 12, 36 + (float) Math.sin(pa) * 12,
                -12 - (float) Math.cos(pa) * 12, 36 - (float) Math.sin(pa) * 12, 5, 0xFF607D8B);
    }

    private void train(Canvas c) {
        path.reset();
        path.moveTo(-88, -34);
        path.lineTo(28, -34);
        path.quadTo(82, -32, 99, 24);
        path.lineTo(99, 42);
        path.lineTo(-88, 42);
        path.quadTo(-99, 42, -99, 32);
        path.lineTo(-99, -24);
        path.quadTo(-99, -34, -88, -34);
        path.close();
        shape(c, 0xFFFAFAFA);
        c.save();
        c.clipPath(path);
        plain(c, -100, 12, 100, 24, 0xFF1E88E5);
        c.restore();
        for (int i = 0; i < 5; i++) win(c, -84 + i * 26, -22, -66 + i * 26, -4);
        poly(c, 0xFF81D4FA, 46, -26, 64, -26, 78, -6, 46, -6);
        circ(c, 92, 30, 5, 0xFFFFF176);
        wheel(c, -68, 52, 10);
        wheel(c, -20, 52, 10);
        wheel(c, 30, 52, 10);
        plain(c, -100, 61, 100, 64, 0xFF78909C);
    }

    private void metro(Canvas c) {
        line(c, -22, -40, -8, -54, 4, 0xFF607D8B);
        line(c, -8, -54, 12, -54, 4, 0xFF607D8B);
        line(c, 12, -54, 26, -40, 4, 0xFF607D8B);
        box(c, -96, -42, 96, 46, 18, 0xFF26A69A);
        plain(c, -94, 16, 94, 24, 0xFFFFCA28);
        for (int i = 0; i < 3; i++) {
            float x0 = -82 + i * 62;
            box(c, x0, -30, x0 + 26, 42, 4, 0xFFB2EBF2);
            thin(c, x0 + 13, -28, x0 + 13, 40, 3, OUT);
        }
        win(c, -48, -30, -24, -6);
        win(c, 14, -30, 38, -6);
        win(c, 76, -30, 90, -6);
        circ(c, 92, 30, 5, 0xFFFFF176);
        wheel(c, -60, 54, 9);
        wheel(c, 60, 54, 9);
    }

    private void truck(Canvas c) {
        box(c, -94, -46, 28, 40, 6, 0xFF90A4AE);
        for (int i = 0; i < 7; i++) thin(c, -80 + i * 17, -40, -80 + i * 17, 34, 3, 0xFF78909C);
        box(c, 32, -16, 94, 46, 13, 0xFFEF5350);
        win(c, 48, -8, 84, 18);
        plain(c, 84, 28, 94, 36, 0xFF37474F);
        circ(c, 88, 26, 5, 0xFFFFF176);
        wheel(c, -64, 46, 16);
        wheel(c, -22, 46, 16);
        wheel(c, 62, 46, 16);
    }

    // ------------------------------------------------------------------ 天空

    private void plane(Canvas c) {
        poly(c, 0xFF42A5F5, -92, -14, -58, -14, -82, -58, -98, -58);
        poly(c, 0xFF64B5F6, -86, 2, -56, 2, -70, 22, -90, 22);
        box(c, -96, -24, 96, 20, 21, 0xFFFAFAFA);
        plain(c, -80, 6, 78, 12, 0xFF42A5F5);
        poly(c, 0xFF42A5F5, -10, 10, 32, 10, -16, 54, -46, 54);
        box(c, -20, 36, 10, 48, 6, 0xFF90A4AE);
        for (int i = 0; i < 6; i++) circ(c, -62 + i * 20, -6, 5, 0xFF81D4FA);
        win(c, 58, -16, 84, -2);
    }

    private void heli(Canvas c) {
        float bob = (float) Math.sin(t * 6) * 1.2f;
        poly(c, 0xFFEF5350, -36, -8, -96, -14, -96, -4, -36, 12);
        poly(c, 0xFFE53935, -96, -12, -82, -12, -92, -38, -100, -38);
        float tr = (float) Math.sin(t * 40);
        line(c, -96, -26 - 12 * tr, -96, -26 + 12 * tr, 4, 0xFFB0BEC5);
        line(c, 20, 30, 24, 48, 5, 0xFF607D8B);
        line(c, -16, 30, -20, 48, 5, 0xFF607D8B);
        line(c, -34, 48, 44, 48, 6, 0xFF607D8B);
        box(c, -42, -24, 54, 34, 26, 0xFFEF5350);
        box(c, 8, -16, 46, 12, 12, 0xFF81D4FA);
        line(c, 4, -24, 4, -40 + bob, 6, 0xFF78909C);
        float ca = (float) Math.cos(t * 30);
        fill.setColor(Color.argb(50, 90, 100, 110));
        rf.set(-88, -48 + bob, 96, -34 + bob);
        c.drawOval(rf, fill);
        line(c, 4 - 92 * ca, -41 + bob, 4 + 92 * ca, -41 + bob, 6, 0xFF546E7A);
    }

    private void rocket(Canvas c) {
        float fl = 30 + 8 * (float) Math.sin(t * 26);
        poly(c, 0xFFFF7043, -14, 52, 14, 52, 0, 52 + fl);
        poly(c, 0xFFFFEE58, -7, 52, 7, 52, 0, 52 + fl * 0.6f);
        poly(c, 0xFFEF5350, -24, 10, -50, 50, -24, 42);
        poly(c, 0xFFEF5350, 24, 10, 50, 50, 24, 42);
        box(c, -11, 40, 11, 54, 4, 0xFF90A4AE);
        box(c, -26, -42, 26, 46, 24, 0xFFFAFAFA);
        plain(c, -24, 14, 24, 22, 0xFFEF5350);
        path.reset();
        path.moveTo(-26, -34);
        path.quadTo(-22, -72, 0, -86);
        path.quadTo(22, -72, 26, -34);
        path.close();
        shape(c, 0xFFEF5350);
        circ(c, 0, -8, 15, 0xFF90A4AE);
        circ(c, 0, -8, 10, 0xFF81D4FA);
    }

    private void balloon(Canvas c) {
        float sw = 2 * (float) Math.sin(t * 2);
        c.save();
        c.rotate(sw, 0, 40);
        line(c, -14, 28, -14, 52, 3, 0xFF8D6E63);
        line(c, 14, 28, 14, 52, 3, 0xFF8D6E63);
        box(c, -18, 48, 18, 70, 5, 0xFFA1887F);
        thin(c, -16, 58, 16, 58, 2.5f, 0xFF8D6E63);
        poly(c, 0xFFEF5350, -18, 18, 18, 18, 11, 36, -11, 36);
        circ(c, 0, -22, 50, 0xFFEF5350);
        clip.reset();
        clip.addCircle(0, -22, 48, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        rf.set(-19, -80, 19, 40);
        fill.setColor(0xFFFFEE58);
        c.drawOval(rf, fill);
        rf.set(-70, -80, -32, 40);
        c.drawOval(rf, fill);
        rf.set(32, -80, 70, 40);
        c.drawOval(rf, fill);
        fill.setColor(Color.argb(60, 30, 20, 50));
        c.drawRect(-60, 12, 60, 40, fill);
        c.restore();
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(OW * 1.4f);
        fill.setColor(OUT);
        c.drawCircle(0, -22, 50, fill);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.argb(110, 255, 255, 255));
        c.drawCircle(-20, -46, 8, fill);
        c.restore();
    }

    // ------------------------------------------------------------------ 水上

    private void ship(Canvas c) {
        float bob = (float) Math.sin(t * 3) * 1.5f;
        c.save();
        c.translate(0, bob);
        box(c, -62, -20, 42, 12, 6, 0xFFFAFAFA);
        box(c, -42, -44, 20, -18, 6, 0xFFFAFAFA);
        win(c, -34, -38, -6, -26);
        win(c, 2, -38, 14, -26);
        for (int i = 0; i < 4; i++) circ(c, -46 + i * 26, -6, 5, 0xFF81D4FA);
        box(c, 26, -52, 50, -20, 4, 0xFFEF5350);
        plain(c, 26, -52, 50, -43, 0xFF37474F);
        for (int i = 0; i < 3; i++) {
            float k = (t * 0.55f + i / 3f) % 1f;
            fill.setColor(Color.argb((int) (200 * (1 - k)), 236, 239, 241));
            c.drawCircle(38 + 12 * k, -58 - 40 * k, 8 + 10 * k, fill);
        }
        path.reset();
        path.moveTo(-98, 8);
        path.lineTo(98, 8);
        path.lineTo(76, 54);
        path.lineTo(-78, 54);
        path.close();
        shape(c, 0xFF1565C0);
        c.save();
        c.clipPath(path);
        plain(c, -100, 8, 100, 18, 0xFFEF5350);
        c.restore();
        for (int i = 0; i < 5; i++) circ(c, -58 + i * 30, 34, 5, 0xFFE3F2FD);
        c.restore();
    }

    private void sailboat(Canvas c) {
        float bob = (float) Math.sin(t * 2.4f) * 2;
        c.save();
        c.rotate(bob, 0, 50);
        poly(c, 0xFFFFFFFF, 6, -66, 6, 28, 62, 28);
        poly(c, 0xFFFF8A80, -6, -50, -6, 28, -50, 28);
        line(c, 0, 34, 0, -70, 6, 0xFF8D6E63);
        float w = (float) Math.sin(t * 7) * 3;
        poly(c, 0xFFFFEE58, 2, -72, 22, -66 + w, 2, -60);
        path.reset();
        path.moveTo(-76, 30);
        path.lineTo(76, 30);
        path.lineTo(54, 62);
        path.lineTo(-54, 62);
        path.close();
        shape(c, 0xFF8D6E63);
        c.save();
        c.clipPath(path);
        plain(c, -80, 30, 80, 38, 0xFFEF5350);
        c.restore();
        c.restore();
    }

    private void sub(Canvas c) {
        float bob = (float) Math.sin(t * 2.2f) * 2;
        c.save();
        c.translate(0, bob);
        float pr = (float) Math.cos(t * 18);
        line(c, -98, 4 - 15 * pr, -98, 4 + 15 * pr, 5, 0xFFB0BEC5);
        line(c, -18, -30, -18, -52, 5, 0xFF78909C);
        line(c, -18, -52, 0, -52, 5, 0xFF78909C);
        box(c, -22, -50, 30, -16, 9, 0xFFFFB300);
        poly(c, 0xFFE0A100, -88, -8, -102, -34, -78, -20);
        box(c, -92, -26, 90, 36, 31, 0xFFFFCA28);
        plain(c, -70, 18, 76, 25, 0xFFEF5350);
        for (int i = 0; i < 4; i++) {
            circ(c, -48 + i * 34, 4, 12, 0xFF90A4AE);
            circ(c, -48 + i * 34, 4, 8, 0xFF81D4FA);
        }
        for (int i = 0; i < 3; i++) {
            float k = (t * 0.8f + i / 3f) % 1f;
            fill.setColor(Color.argb((int) (190 * (1 - k)), 255, 255, 255));
            c.drawCircle(-104 - 6 * k, 6 - 56 * k, 4 + 5 * k, fill);
        }
        c.restore();
    }

    private void boat(Canvas c) {
        float bob = (float) Math.sin(t * 2.8f) * 2.5f;
        c.save();
        c.rotate(bob, 0, 50);
        float pa = 0.5f * (float) Math.sin(t * 3);
        c.save();
        c.rotate(pa * 20, 6, 10);
        line(c, -34, -34, 52, 54, 6, 0xFF8D6E63);
        poly(c, 0xFFFFA726, 44, 40, 62, 50, 56, 68, 38, 58);
        c.restore();
        path.reset();
        path.moveTo(-90, 10);
        path.lineTo(90, 10);
        path.quadTo(74, 60, 0, 60);
        path.quadTo(-74, 60, -90, 10);
        path.close();
        shape(c, 0xFFFFA726);
        c.save();
        c.clipPath(path);
        plain(c, -100, 10, 100, 20, 0xFFFFF3E0);
        c.restore();
        box(c, -26, 18, 26, 28, 4, 0xFFA1887F);
        c.restore();
    }

    // ------------------------------------------------------------------ 调度车

    /** 调度车（本地单位，车尾朝左车头朝右，地面 y = 0，中心 x = 0）：平板 + 驾驶室。货物自己叠在平板上。 */
    void truckBody(Canvas c, float time, float wob) {
        t = time;
        if (pics != null && pics.truck(c, wob)) return;
        box(c, -146, -52, 136, -30, 7, 0xFF546E7A);
        box(c, -150, -66, 84, -48, 6, 0xFFFFB300);
        for (int i = 0; i < 8; i++) {
            float x = -134 + i * 28;
            thin(c, x, -64, x + 10, -50, 4, 0xFF3B2A2F);
        }
        box(c, 82, -104, 142, -30, 15, 0xFFFF7043);
        rf.set(94, -94, 132, -62);
        c.drawRoundRect(rf, 6, 6, ol);
        fill.setColor(0xFF81D4FA);
        c.drawRoundRect(rf, 6, 6, fill);
        box(c, 106, -118, 122, -106, 4, flash() ? 0xFFFFEE58 : 0xFFFFA000);
        circ(c, 138, -46, 6, 0xFFFFF176);
        plain(c, 134, -38, 146, -32, 0xFF37474F);
        wheel(c, -100, -24, 24);
        wheel(c, -36, -24, 24);
        wheel(c, 108, -24, 24);
    }

    /** 驾驶室窗口（本地单位）：司机的脸画在这里。 */
    static final float WIN_L = 94, WIN_T = -94, WIN_R = 132, WIN_B = -62;
}
