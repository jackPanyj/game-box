package com.jack.tvfirework;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 游戏盒子传进来的家长设置（每个游戏里都有一份一样的，由 common/KidCare.java.tmpl 生成，别手改）：
 * - 宝宝模式：KidCare.baby() 为 true 时游戏变简单（更慢、命更多、不会一下就输）
 * - 休息提醒：玩到盒子设定的时间，打开盒子里的“休息一下”页面
 * 直接启动游戏（不经过盒子）时两项都关。
 */
final class KidCare {
    private static boolean baby;
    private static long restAt, restMs;   // elapsedRealtime 到 restAt 就提醒；0 = 不提醒
    private static Activity current;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable CHECK = new Runnable() {
        @Override public void run() { check(); }
    };

    private KidCare() { }

    static void init(Activity a) {
        Intent i = a.getIntent();
        baby = i.getBooleanExtra("kid_baby", false);
        restAt = i.getLongExtra("kid_rest_at", 0);
        restMs = i.getLongExtra("kid_rest_ms", 0);
        Tune.init(a);   // 调参面板：菜单键 / 手机「选择」键打开
    }

    static boolean baby() { return baby; }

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
