package com.jack.tvdino;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Random;

/**
 * 插画小恐龙的骨架动画：图是 covergen/svg/tvdino-art/dino.svg 拆出来的几层（尾巴、远近两条腿、两只小手、头），
 * 这里按动作给每层算角度，再绕各自的关节转着画上去。
 * 跑：两腿前后交替、身子一颠一颠、尾巴甩；跳：腿收起来、小手举高；落地压扁再弹回；受伤换表情、腿乱蹬。
 * 所有角度都是"目标值"，当前值每帧往目标靠（指数缓动），换动作时不会一下子跳过去。
 * 画布是 320×320，两脚中点在 (160, 305)。
 */
final class Rig {
    private static final float CANVAS = 320, FOOT_Y = 305, FOOT_X = 160;
    private static final float BLINK = 0.13f;

    private final Random random = new Random();
    private final RectF dst = new RectF();
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);

    // 当前角度（度），正数 = 顺时针。腿、手往下挂着时，顺时针 = 往后（左边）摆；尾巴朝左伸，顺时针 = 往上翘
    private float legN, legF, armN, armF, tail, head, lean, bob;
    private float t, phase, blinkAt = 1.5f;
    private float sq, sqV;   // 压扁回弹：正数扁、负数长
    private int pose = Toon.IDLE;

    /** 起跳：身子拉长。 */
    void jump(float k) { sqV -= 7 * k; }

    /** 落地：压扁再弹回，k 越大压得越狠。 */
    void land(float k) { sqV += 9 * k; }

    void hurt() { sqV += 5; }

    void update(float dt, int pose, float walkSpeed) {
        this.pose = pose;
        t += dt;
        if (pose == Toon.RUN || pose == Toon.WALK) phase += dt * (pose == Toon.RUN ? 7 + 9 * walkSpeed : 6);
        sqV += (-380 * sq - 15 * sqV) * dt;
        sq += sqV * dt;
        if (t > blinkAt + BLINK) blinkAt = t + (random.nextFloat() < 0.25f ? 0.25f : 2 + random.nextFloat() * 3.5f);   // 偶尔连眨两下

        float s = (float) Math.sin(phase), s2 = (float) Math.sin(phase * 2);
        float tLegN, tLegF, tArmN, tArmF, tTail, tHead, tLean = 0, tBob = 0;
        switch (pose) {
            case Toon.RUN:
            case Toon.WALK: {
                float a = pose == Toon.RUN ? 34 : 24;
                tLegN = a * s; tLegF = -a * s;
                tArmN = -28 * s; tArmF = 28 * s;
                tTail = 7 * s2 - 3; tHead = 2.5f * s2;
                tLean = pose == Toon.RUN ? 5 : 2;
                tBob = Math.abs((float) Math.cos(phase)) * (pose == Toon.RUN ? 0.045f : 0.03f);   // 每迈一步颠一下
                break;
            }
            case Toon.JUMP:   // 往上蹿：腿收到身子底下、小手举高、尾巴翘起来
                tLegN = -38; tLegF = -22; tArmN = -55; tArmF = -40; tTail = 14; tHead = -5; tLean = -4;
                break;
            case Toon.FALL:   // 往下落：腿伸出去准备着地、小手张开
                tLegN = -14; tLegF = 12; tArmN = -30; tArmF = -18; tTail = 4 + 4 * (float) Math.sin(t * 10); tHead = 4; tLean = 3;
                break;
            case Toon.HURT: {   // 哎哟：腿乱蹬、小手乱挥、尾巴耷拉
                float w = (float) Math.sin(t * 22);
                tLegN = 18 * w; tLegF = -14 * w; tArmN = -50 + 25 * w; tArmF = -40 - 20 * w; tTail = -10; tHead = -6 * w;
                break;
            }
            case Toon.HAPPY: {   // 开心：原地蹦、两只手举起来挥、尾巴摇
                float w = (float) Math.sin(t * 8);
                tLegN = 6 * w; tLegF = -6 * w; tArmN = -70 + 18 * w; tArmF = -60 - 18 * w;
                tTail = 10 + 8 * (float) Math.sin(t * 11); tHead = -4 + 3 * w;
                tBob = Math.abs((float) Math.sin(t * 5)) * 0.06f;
                break;
            }
            case Toon.SAD:   // 有点难过：低头、手垂着、尾巴拖地
                tLegN = 4; tLegF = -4; tArmN = 12; tArmF = 10; tTail = -12; tHead = 9 + 2 * (float) Math.sin(t * 1.5f); tLean = 4;
                break;
            default:   // 站着（暂停、坐着）：慢慢呼吸、尾巴轻轻摆
                tLegN = 3; tLegF = -3; tArmN = 6 * (float) Math.sin(t * 2.2f); tArmF = -tArmN;
                tTail = 5 * (float) Math.sin(t * 1.8f); tHead = 2 * (float) Math.sin(t * 1.3f);
        }
        float k = Math.min(1, dt * (pose == Toon.RUN || pose == Toon.WALK ? 22 : 12));   // 跑步跟得紧，别的动作慢慢过渡
        legN += (tLegN - legN) * k; legF += (tLegF - legF) * k;
        armN += (tArmN - armN) * k; armF += (tArmF - armF) * k;
        tail += (tTail - tail) * k; head += (tHead - head) * k;
        lean += (tLean - lean) * k; bob += (tBob - bob) * k;
    }

    private String headLayer() {
        switch (pose) {
            case Toon.HAPPY: case Toon.JUMP: return "headhappy";
            case Toon.HURT: return "headhurt";
            case Toon.SAD: return "headsad";
            default: return t >= blinkAt && t < blinkAt + BLINK ? "headblink" : "head";
        }
    }

    private float angle(String layer) {
        switch (layer) {
            case "legnear": return legN;
            case "legfar": return legF;
            case "arm": return armN;
            case "armfar": return armF;
            case "tail": return tail;
            default: return layer.startsWith("head") ? head : 0;
        }
    }

    /**
     * 两脚中点放在 (x, y)，小恐龙身高约 size。没有插画分层时返回 false，调用方用代码画的小恐龙。
     * withShadow：自己画脚下的影子（游戏里地上的影子由游戏画，结算卡片上的要自己画）。
     */
    boolean draw(Canvas c, Art art, float x, float y, float size, int alpha, boolean withShadow) {
        ArrayList<Art.Layer> ls = art.layers("dino");
        if (ls == null) return false;
        float h = size * 1.12f, sc = h / CANVAS;
        if (withShadow) {
            shadow.setColor(Color.argb((int) (60 * alpha / 255f), 0, 0, 0));
            dst.set(x - h * 0.28f, y - h * 0.025f, x + h * 0.28f, y + h * 0.025f);
            c.drawOval(dst, shadow);
        }
        c.save();
        c.translate(0, -bob * h);
        c.rotate(lean, x, y);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f, x, y);
        dst.set(x - FOOT_X * sc, y - FOOT_Y * sc, x + (CANVAS - FOOT_X) * sc, y + (CANVAS - FOOT_Y) * sc);
        String hl = headLayer();
        for (int z = -1; z <= 1; z++) {
            if (z == 0) art.drawRot(c, "dino_base.webp", dst, 0, 0, 0, alpha);
            for (Art.Layer l : ls) {
                if (l.z != z) continue;
                if (l.name.startsWith("head") && !l.name.equals(hl)) continue;
                art.drawRot(c, "dino_" + l.name + ".webp", dst, angle(l.name), dst.left + l.px * sc, dst.top + l.py * sc, alpha);
            }
        }
        c.restore();
        return true;
    }
}
