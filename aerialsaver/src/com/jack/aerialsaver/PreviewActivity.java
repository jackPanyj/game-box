package com.jack.aerialsaver;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

/** 桌面图标：打开就放一次航拍屏保（也顺便让应用脱离「从没打开过」状态，之后才能收到闲置广播）。 */
public class PreviewActivity extends Activity {
    static void startAerial(Context ctx) {
        Intent i = new Intent();
        i.setComponent(new ComponentName("com.neilturner.aerialviews",
                "com.neilturner.aerialviews.ui.screensaver.TestActivity"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ctx.startActivity(i);
        Log.i(SaverReceiver.TAG, "已打开 Aerial Views");
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            startAerial(this);
        } catch (Exception e) {
            Toast.makeText(this, "没找到 Aerial Views，请先安装它", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
