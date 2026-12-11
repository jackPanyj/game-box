package com.jack.tvcross;

import android.graphics.Canvas;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Random;

/**
 * 插画小鸭子的骨架动画：图是 covergen/svg/tvcross-art/duck.svg 拆出来的几层（两只脚、身子、头、两只翅膀），
 * 这里按动作给每层算角度，再绕各自的关节转着画上去。
 * 跳一格：起跳压扁再拉长、翅膀往上一扑、小脚收起来；落地翅膀放下、身子压扁弹回。
 * 站着眨眼、翅膀轻轻动；开心扑腾翅膀；被车碰到换成「哎哟」的脸。
 * 往左右跳时转成侧面（duckside.svg，朝右画，往左跳时左右翻过来），前后跳转回正面；
 * 转身是"压扁到一条线 → 换一面 → 展开"，0.16 秒，用余弦缓动。
 * 角度都是目标值，当前值每帧往目标靠（指数缓动），换动作不会一下子跳过去。
 * 画布 256×256，两脚中点在 (128, 248)。
 */
final class DuckRig {
    private static final float CANVAS = 256, FOOT_Y = 248, FOOT_X = 128;
    private static final float BLINK = 0.13f;

    private final Random random = new Random();
    private final RectF dst = new RectF();

    // 当前角度（度）。左翅膀负数 = 往上扑、右翅膀正数 = 往上扑；左脚正数 / 右脚负数 = 往里收
    private float wingL, wingR, footL, footR, head, lean, bob;
    private float t, blinkAt, sq, sqV;
    private int pose = Toon.IDLE;
    // 朝向：0 正面，1 朝右的侧面，-1 朝左的侧面。转身时从 from 转到 to，turn 从 0 走到 1
    private int from, to;
    private float turn = 1;
    private static final float TURN_T = 0.16f;

    DuckRig() { blinkAt = 1 + random.nextFloat() * 2; t = random.nextFloat() * 6; }

    /** 起跳：先拉长。 */
    void jump(float k) { sqV -= 7 * k; }

    /** 落地 / 撞墙：压扁再弹回。 */
    void land(float k) { sqV += 8 * k; }

    void hurt() { sqV += 5; }

    /** view：要朝哪边（0 正面，1 右，-1 左）。 */
    void update(float dt, int pose, int view) {
        this.pose = pose;
        t += dt;
        if (view != to) {
            if (turn >= 1) { from = to; turn = 0; }
            else if (turn < 0.5f) { /* 前一半还在收旧的那面：直接改成转去新方向 */ }
            else { from = to; turn = 1 - turn; }   // 已经换到新面了：从现在的宽度往回收
            to = view;
        }
        turn = Math.min(1, turn + dt / TURN_T);
        float side = to == 0 ? 0 : 1;   // 侧面时往前倾（翻转在画的时候做）
        sqV += (-400 * sq - 16 * sqV) * dt;
        sq += sqV * dt;
        if (t > blinkAt + BLINK) blinkAt = t + (random.nextFloat() < 0.25f ? 0.25f : 2 + random.nextFloat() * 3.5f);   // 偶尔连眨两下

        float wl, wr, fl, fr, hd, ln = 0, bb = 0;
        switch (pose) {
            case Toon.JUMP:   // 往上蹿：翅膀高高扑起来，小脚收起
                wl = -42; wr = 42; fl = 22; fr = -22; hd = -3 * side; ln = 8 * side;
                break;
            case Toon.FALL:   // 往下落：翅膀张着当降落伞，脚伸出来准备踩
                wl = -16; wr = 16; fl = 6; fr = -6; hd = 0; ln = 5 * side;
                break;
            case Toon.HAPPY: {   // 开心：扑腾扑腾、原地小蹦
                float w = (float) Math.sin(t * 13);
                wl = -26 - 18 * w; wr = 26 + 18 * w; fl = 4 * w; fr = 4 * w;
                hd = 5 * (float) Math.sin(t * 4); bb = Math.abs((float) Math.sin(t * 5)) * 0.05f;
                break;
            }
            case Toon.HURT: {   // 哎哟：翅膀乱挥、晃脑袋
                float w = (float) Math.sin(t * 24);
                wl = -30 + 22 * w; wr = 30 + 22 * w; fl = 10 * w; fr = 10 * w; hd = 9 * w;
                break;
            }
            case Toon.SAD:   // 有点难过：翅膀耷拉、低着头
                wl = 12; wr = -12; fl = 0; fr = 0; hd = 6 + 2 * (float) Math.sin(t * 1.5f);
                break;
            default: {   // 站着：慢慢呼吸，翅膀偶尔动一动，脑袋轻轻晃
                float w = (float) Math.sin(t * 2.3f);
                wl = -4 - 3 * w; wr = 4 + 3 * w; fl = 0; fr = 0; hd = 3 * (float) Math.sin(t * 1.4f);
            }
        }
        float k = Math.min(1, dt * (pose == Toon.JUMP || pose == Toon.FALL ? 30 : 12));   // 跳的时候跟得紧（一跳才 0.17 秒）
        wingL += (wl - wingL) * k; wingR += (wr - wingR) * k;
        footL += (fl - footL) * k; footR += (fr - footR) * k;
        head += (hd - head) * k; lean += (ln - lean) * k; bob += (bb - bob) * k;
    }

    private String headLayer() {
        switch (pose) {
            case Toon.HAPPY: return "headhappy";
            case Toon.HURT: return "headhurt";
            case Toon.SAD: return "headsad";
            default: return t >= blinkAt && t < blinkAt + BLINK ? "headblink" : "head";
        }
    }

    private float angle(String layer) {
        switch (layer) {
            case "wing": return -wingL;   // 侧面那只翅膀：顺时针转是往上扑
            case "footn": case "footf": return footL;   // 侧面：正数往后收
            case "wl": return -wingL;   // 画上翅膀根在内侧，顺时针转才是往外抬，所以和上面记的方向反过来
            case "wr": return -wingR;
            case "footl": return footL;
            case "footr": return footR;
            default: return layer.startsWith("head") ? head : 0;
        }
    }

    /** 两脚中点放在 (x, y)，整张画布高 size。没有插画分层时返回 false，调用方用代码画的小鸭子。 */
    boolean draw(Canvas c, Art art, float x, float y, float size, int alpha) {
        if (art.layers("duck") == null) return false;
        // 转身：前一半画旧朝向、宽度从 1 收到 0；后一半画新朝向、宽度从 0 展开到 1
        int view = turn < 0.5f ? from : to;
        float w = Math.abs((float) Math.cos(Math.PI * turn));
        if (turn >= 1) w = 1;
        String key = view != 0 && art.layers("duckside") != null ? "duckside" : "duck";
        ArrayList<Art.Layer> ls = art.layers(key);
        float sc = size / CANVAS;
        c.save();
        c.translate(0, -bob * size);
        c.scale((view < 0 && key.equals("duckside") ? -1 : 1) * Math.max(0.04f, w), 1, x, y);
        c.rotate(key.equals("duckside") ? lean : lean * view, x, y);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f, x, y);
        dst.set(x - FOOT_X * sc, y - FOOT_Y * sc, x + (CANVAS - FOOT_X) * sc, y + (CANVAS - FOOT_Y) * sc);
        String hl = headLayer();
        for (int z = -1; z <= 1; z++) {
            if (z == 0) art.drawRot(c, key + "_base.webp", dst, 0, 0, 0, alpha);
            for (Art.Layer l : ls) {
                if (l.z != z) continue;
                if (l.name.startsWith("head") && !l.name.equals(hl)) continue;
                art.drawRot(c, key + "_" + l.name + ".webp", dst, angle(l.name), dst.left + l.px * sc, dst.top + l.py * sc, alpha);
            }
        }
        c.restore();
        return true;
    }
}
