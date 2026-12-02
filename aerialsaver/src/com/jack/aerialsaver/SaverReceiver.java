package com.jack.aerialsaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 小米电视闲置时系统会发 com.duokan.intent.action.show.screensaver，
 * 小米自带屏保（com.mitv.screensaver）收到后弹出它的屏保界面。
 * 我们也收这个广播：稍等一下，让小米屏保先起来，再让它退出，然后打开 Aerial Views。
 */
public class SaverReceiver extends BroadcastReceiver {
    static final String TAG = "AerialSaver";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        Log.i(TAG, "收到 " + intent.getAction());
        // 只认「显示屏保」；其它（比如安装后用 adb 发的唤醒广播）只记日志
        if (!"com.duokan.intent.action.show.screensaver".equals(intent.getAction())) return;
        final Context app = ctx.getApplicationContext();
        final PendingResult pr = goAsync();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    // 正在放视频/音乐就不打扰（系统有时播放中也会发这个广播，小米屏保自己会忽略）
                    AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null && am.isMusicActive()) { Log.i(TAG, "正在播放，跳过"); return; }
                    // 让小米屏保退出，免得看完航拍还要再按一次键关它
                    Intent exit = new Intent("com.duokan.intent.action.exit.screensaver");
                    exit.setPackage("com.mitv.screensaver");
                    app.sendBroadcast(exit);
                    PreviewActivity.startAerial(app);
                } catch (Exception e) {
                    Log.w(TAG, "打开航拍失败", e);
                } finally {
                    pr.finish();
                }
            }
        }, 1200);
    }
}
