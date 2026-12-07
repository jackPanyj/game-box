package com.jack.tvgames;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 盒子自己检查更新：打开盒子时在后台查 GitHub 最新 Release，有新版就把 APK 下到缓存目录，
 * 家长在「家长设置 → 软件更新」按 OK 时交给系统安装界面。见 docs/update-prompt/design.md。
 * 出任何错都只把状态设成 FAILED，不弹窗、不打断。界面只读这里的静态状态。
 */
final class Updater {
    static final int IDLE = 0, CHECKING = 1, LATEST = 2, READY = 3, FAILED = 4, NO_INSTALLER = 5;
    static volatile int state = IDLE;
    static volatile int newBuild = -1;
    /** 状态变了在主线程上调用（盒子拿来重绘）；盒子不在前台时为 null。 */
    static volatile Runnable onChange;

    private static final String TAG = "Updater";
    private static final String API = "https://api.github.com/repos/jackPanyj/game-box/releases/latest";
    private static final long INTERVAL = 6 * 3600 * 1000L;
    private static final AtomicBoolean running = new AtomicBoolean();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Updater() {}

    static int currentBuild(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    /** 已下好的完整安装包：update-<序号>.apk，序号比当前版本大才算；没有返回 null。 */
    static File readyFile(Context ctx) {
        int cur = currentBuild(ctx), best = -1;
        File found = null;
        File[] fs = ctx.getCacheDir().listFiles();
        if (fs == null) return null;
        for (File f : fs) {
            int n = buildOfFile(f.getName());
            if (n > cur && n > best) { best = n; found = f; }
        }
        return found;
    }

    private static int buildOfFile(String name) {
        if (!name.startsWith("update-") || !name.endsWith(".apk")) return -1;
        try {
            return Integer.parseInt(name.substring(7, name.length() - 4));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** force = 家长手动按了「重试」，不管 6 小时间隔。 */
    static void check(Context context, boolean force) {
        final Context ctx = context.getApplicationContext();
        final SharedPreferences prefs = ctx.getSharedPreferences("updater", Context.MODE_PRIVATE);
        cleanOld(ctx);
        File ready = readyFile(ctx);
        if (ready != null) {   // 上次已经下好了，不用再联网
            newBuild = buildOfFile(ready.getName());
            set(READY);
            return;
        }
        long now = System.currentTimeMillis(), last = prefs.getLong("update_checked", 0);
        if (!force && now - last >= 0 && now - last < INTERVAL) {
            if (state == IDLE && prefs.getBoolean("update_latest", false)) set(LATEST);
            return;
        }
        if (!running.compareAndSet(false, true)) return;
        set(CHECKING);
        new Thread(new Runnable() {
            @Override public void run() {
                int result = FAILED;
                try {
                    result = fetch(ctx);
                    prefs.edit().putLong("update_checked", System.currentTimeMillis())
                            .putBoolean("update_latest", result == LATEST).apply();
                } catch (Throwable t) {
                    Log.i(TAG, "check failed: " + t);
                } finally {
                    running.set(false);
                    set(result);
                }
            }
        }, "updater").start();
    }

    /** 查 + 下载，返回 LATEST 或 READY；失败抛异常。 */
    private static int fetch(Context ctx) throws Exception {
        UpdateInfo info = UpdateInfo.parse(new String(get(API), "UTF-8"));
        int cur = currentBuild(ctx);
        if (!info.isNewerThan(cur)) {
            Log.i(TAG, "latest build=" + info.build + " current=" + cur);
            return LATEST;
        }
        File dir = ctx.getCacheDir();
        File part = new File(dir, "update.apk.part");
        HttpURLConnection c = open(info.apkUrl);
        long got = 0;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); got += n; }
        } finally {
            c.disconnect();
        }
        if (got != info.size) {   // 半截文件不能拿去装
            part.delete();
            throw new IllegalStateException("size " + got + " != " + info.size);
        }
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (buildOfFile(f.getName()) >= 0) f.delete();
        File apk = new File(dir, "update-" + info.build + ".apk");
        if (!part.renameTo(apk)) throw new IllegalStateException("rename failed");
        newBuild = info.build;
        Log.i(TAG, "ready build=" + info.build + " size=" + got);
        return READY;
    }

    /** 装好新版后，缓存里的旧安装包没用了。 */
    private static void cleanOld(Context ctx) {
        int cur = currentBuild(ctx);
        File[] fs = ctx.getCacheDir().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            int n = buildOfFile(f.getName());
            if (n >= 0 && n <= cur) f.delete();
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);   // 附件地址会跳到 objects.githubusercontent.com（同是 https）
        c.setRequestProperty("User-Agent", "game-box-updater");   // GitHub API 要求带 UA
        c.setRequestProperty("Accept", "application/vnd.github+json");
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); throw new IllegalStateException("HTTP " + code + " " + url); }
        return c;
    }

    private static byte[] get(String url) throws Exception {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    /** 打开系统安装界面；还没允许「小游戏」安装应用时，先打开那个设置页。 */
    static void install(Activity a) {
        try {
            if (readyFile(a) == null) { set(IDLE); check(a, true); return; }
            if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
                try {
                    a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + a.getPackageName())));
                    return;
                } catch (ActivityNotFoundException e) {
                    // 有的电视系统删了这个设置页：直接开安装界面，它自己会提示去允许
                    Log.i(TAG, "no unknown-sources page, opening installer directly");
                }
            }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.parse("content://" + ApkProvider.AUTHORITY + "/update.apk"), ApkProvider.MIME);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {   // 安装包还在，状态别写成「检查失败」：那样按 OK 只会重查，绕回来还是装不上
            Log.i(TAG, "install failed: " + e);
            set(NO_INSTALLER);
        }
    }

    private static void set(final int s) {
        state = s;
        main.post(new Runnable() {
            @Override public void run() {
                Runnable r = onChange;
                if (r != null) r.run();
            }
        });
    }
}
