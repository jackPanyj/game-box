package com.jack.covergen;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 封面生成器：把每个游戏的海报封面画成 1280×720 的 PNG，存到
 * /sdcard/Android/data/com.jack.covergen/files/covers/<id>.png，用 adb pull 取出来。
 * 启动参数 --es only "tvhop,tvdino" 只画这几个。
 */
public class CoverGenActivity extends Activity {
    static final int W = 1280, H = 720;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final TextView tv = new TextView(this);
        tv.setTextSize(28);
        setContentView(tv);
        String only = getIntent().getStringExtra("only");
        List<Cover> all = new ArrayList<Cover>();
        CoversA.register(all); CoversB.register(all); CoversC.register(all); CoversD.register(all); CoversE.register(all); CoversF.register(all); CoversG.register(all); CoversH.register(all);
        File dir = new File(getExternalFilesDir(null), "covers");
        dir.mkdirs();
        StringBuilder log = new StringBuilder();
        int n = 0;
        for (Cover cv : all) {
            if (only != null && !("," + only + ",").contains("," + cv.id() + ",")) continue;
            try {
                Bitmap bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bm);
                Ui ui = new Ui();
                float s = W / 1600f;
                ui.frame(s, 0, 0, W, H);
                cv.draw(new Kit(c, ui, s));
                FileOutputStream out = new FileOutputStream(new File(dir, cv.id() + ".png"));
                bm.compress(Bitmap.CompressFormat.PNG, 100, out);
                out.close();
                bm.recycle();
                n++;
            } catch (Throwable e) {
                log.append(cv.id()).append(" 出错: ").append(e).append('\n');
            }
        }
        try {
            FileOutputStream o = new FileOutputStream(new File(dir, "done.txt"));
            o.write(("画好 " + n + " 张\n" + log).getBytes("UTF-8"));
            o.close();
        } catch (Exception ignored) { }
        tv.setText("画好 " + n + " 张\n" + log);
    }
}
