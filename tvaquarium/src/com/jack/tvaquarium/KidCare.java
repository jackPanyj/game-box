package com.jack.tvaquarium;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 游戏盒子传进来的家长设置（每个游戏里都有一份一样的，由 common/KidCare.java.tmpl 生成，别手改）：
 * - 宝宝模式：KidCare.baby() 为 true 时游戏变简单（更慢、命更多、不会一下就输）
 * - 休息提醒：玩到盒子设定的时间，打开盒子里的“休息一下”页面
 * - 画面风格：KidCare.art() 为 true 时，有手绘插画素材的游戏用插画；false（简笔卡通）时都用代码画
 * - 字体：KidCare.regular() / bold()，合集包里是霞鹜文楷（assets/font/wenkai.ttf，见 common/font/）；
 *   单独装的游戏没有这个文件，用系统字体
 * 直接启动游戏（不经过盒子）时宝宝模式、休息提醒都关，画面用手绘插画。
 */
final class KidCare {
    private static boolean baby, art = true;
    private static long restAt, restMs;   // elapsedRealtime 到 restAt 就提醒；0 = 不提醒
    private static Activity current;
    private static Typeface face, faceBold;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable CHECK = new Runnable() {
        @Override public void run() { check(); }
    };

    private KidCare() { }

    static void init(Activity a) {
        Intent i = a.getIntent();
        baby = i.getBooleanExtra("kid_baby", false);
        art = i.getBooleanExtra("kid_art", true);
        restAt = i.getLongExtra("kid_rest_at", 0);
        restMs = i.getLongExtra("kid_rest_ms", 0);
        Tune.init(a);   // 调参面板：菜单键 / 手机「选择」键打开
        Emo.init(a, art);   // 手绘 emoji（画面风格选手绘插画、合集包里有图时）
        ChrArt.init(a, art);   // 手绘角色（Toon / Critter）
        if (face == null) {
            try {
                face = Typeface.createFromAsset(a.getAssets(), "font/wenkai.ttf");
                faceBold = Typeface.create(face, Typeface.BOLD);   // 只有 Medium 一个字重，粗体靠合成加粗
            } catch (RuntimeException e) {
                face = null;   // 没打进包（单独装的游戏）：用系统字体
            }
        }
    }

    /** 游戏里的字体（常规）：合集包里是霞鹜文楷，缺字时系统自动补字。 */
    static Typeface regular() { return face != null ? face : Typeface.DEFAULT; }

    /** 游戏里的字体（加粗）。 */
    static Typeface bold() { return faceBold != null ? faceBold : Typeface.DEFAULT_BOLD; }

    static boolean baby() { return baby; }

    static boolean art() { return art; }

    static void resume(Activity a) {
        current = a;
        PhonePad.start(a);   // 手机当手柄：手机浏览器打开盒子里显示的网址就能控制
        H.removeCallbacks(CHECK);
        H.postDelayed(CHECK, 2000);
    }

    static void pause() {
        current = null;
        PhonePad.stop();
        H.removeCallbacks(CHECK);
    }

    private static void check() {
        if (current == null) return;
        if (restAt > 0 && SystemClock.elapsedRealtime() >= restAt) {
            // 休息页要停 1 分钟，回来之后重新计时
            restAt = restMs > 0 ? SystemClock.elapsedRealtime() + restMs + 60000 : 0;
            try {
                Intent i = new Intent();
                i.setClassName("com.jack.tvgames", "com.jack.tvgames.RestActivity");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                current.startActivity(i);
            } catch (Exception ignored) {
                // 没装游戏盒子就算了
            }
            return;
        }
        H.postDelayed(CHECK, 10000);
    }
}
