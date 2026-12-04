package com.jack.tvgames;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * 让 ADB 调试一直开着。小米等电视重启后会把 ADB 关掉，电脑就没法再通过 Wi-Fi 装更新。
 *
 * 需要 WRITE_SECURE_SETTINGS 权限，普通应用自己拿不到，要用电脑授权一次：
 *   adb shell pm grant com.jack.tvgames android.permission.WRITE_SECURE_SETTINGS
 * 没授权时什么也不做。
 */
public class AdbKeeper extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) { ensure(c); }

    static void ensure(Context c) {
        try {
            if (Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) != 1)
                Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 1);
        } catch (Exception ignored) {
            // 没授权：不动它
        }
    }
}
