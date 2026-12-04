package com.jack.tvgames;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

/**
 * 让 ADB 调试一直开着。小米电视开机约 2 分钟后会把 ADB 关掉，电脑就没法再通过 Wi-Fi 装更新。
 * 所以开机时不光检查一次，还用闹钟在开机后 15 分钟内多复查几次。
 *
 * 需要 WRITE_SECURE_SETTINGS 权限，普通应用自己拿不到，要用电脑授权一次：
 *   adb shell pm grant com.jack.tvgames android.permission.WRITE_SECURE_SETTINGS
 * 没授权时什么也不做。
 */
public class AdbKeeper extends BroadcastReceiver {
    private static final String TAG = "AdbKeeper";
    private static final String CHECK = "com.jack.tvgames.ADB_CHECK";
    private static final int[] RECHECK_MIN = {1, 2, 3, 5, 10, 15};
    private static final long BOOT_WINDOW = 15 * 60000L;

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        ensure(c);
        if (!CHECK.equals(a)) scheduleRechecks(c);   // 开机广播：排上后面的复查
    }

    /** 打开盒子时调用：检查一次；如果刚开机不久，也排上复查（开机广播可能被系统拦了）。 */
    static void onHubOpen(Context c) {
        ensure(c);
        if (SystemClock.elapsedRealtime() < BOOT_WINDOW) scheduleRechecks(c);
    }

    static void ensure(Context c) {
        try {
            if (Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) != 1) {
                Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 1);
                Log.i(TAG, "ADB was off, turned it back on");
            }
        } catch (Exception e) {
            // 没授权：不动它
        }
    }

    private static void scheduleRechecks(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            long now = SystemClock.elapsedRealtime();
            for (int k = 0; k < RECHECK_MIN.length; k++) {
                long at = RECHECK_MIN[k] * 60000L;
                if (at <= now) at = now + (k + 1) * 60000L;   // 盒子晚打开时，从现在起往后排
                Intent i = new Intent(c, AdbKeeper.class).setAction(CHECK);
                PendingIntent pi = PendingIntent.getBroadcast(c, 100 + k, i, PendingIntent.FLAG_UPDATE_CURRENT);
                if (Build.VERSION.SDK_INT >= 19) am.setExact(AlarmManager.ELAPSED_REALTIME, at, pi);
                else am.set(AlarmManager.ELAPSED_REALTIME, at, pi);
            }
            Log.i(TAG, "rechecks scheduled");
        } catch (Exception e) {
            Log.w(TAG, "schedule failed", e);
        }
    }
}
