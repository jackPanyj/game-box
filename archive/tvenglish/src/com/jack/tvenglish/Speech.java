package com.jack.tvenglish;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 课文读音：用 SoundPool 预加载一个单元的全部短音频，按顺序播放，两段之间隔 250 ms。
 * 路径形如 "en/kite"、"zh/kite"、"zh/d1_2"（不带 tvenglish/ 前缀和 .ogg）。时长来自 assets/tvenglish/len.txt，
 * 下一段用 Handler 按时长排队。不受音乐 / 音效开关影响；播放期间用 Music.duck 压低音乐。
 * 约定：say 时某段还没加载完，就等它加载完成再播（不丢）；len.txt 里没有或文件加载失败的段落跳过并打 Log.w。
 */
final class Speech {
    private static final String TAG = "Speech";
    private static final String BASE = "tvenglish/";
    private static final int GAP_MS = 250;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, Integer> lens = new HashMap<String, Integer>();
    private final Map<String, Integer> ids = new HashMap<String, Integer>();     // 路径 -> soundId
    private final Map<Integer, String> byId = new HashMap<Integer, String>();
    private final Set<Integer> ready = new HashSet<Integer>();
    private final Set<Integer> failed = new HashSet<Integer>();
    private SoundPool pool;

    private String[] queue = new String[0];
    private int pos;
    private int gen;            // 每次 say / stop 加一，作废已排队的回调
    private int streamId;
    private String current;
    private boolean busy;
    private String waiting;     // 正在等加载完成的路径

    Speech(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(BASE + "len.txt"), "UTF-8"));
            String s;
            while ((s = r.readLine()) != null) {
                int t = s.indexOf('\t');
                if (t <= 0) continue;
                String p = s.substring(0, t);
                if (p.endsWith(".ogg")) p = p.substring(0, p.length() - 4);
                try { lens.put(p, Integer.parseInt(s.substring(t + 1).trim())); } catch (NumberFormatException ignored) { }
            }
            r.close();
        } catch (Exception e) {
            Log.w(TAG, "len.txt unreadable: " + e);
        }
        newPool();
    }

    private void newPool() {
        pool = new SoundPool.Builder().setMaxStreams(2)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool sp, int soundId, int status) {
                // 过期回调：池子已释放 / 换了单元（byId 里没有这个 id 了）就忽略
                if (sp != pool || !byId.containsKey(soundId)) { Log.d(TAG, "stale load " + soundId); return; }
                String p = byId.get(soundId);
                if (status == 0) ready.add(soundId); else { failed.add(soundId); Log.w(TAG, "load failed " + p); }
                if (p != null && p.equals(waiting)) { waiting = null; playCurrent(gen); }
            }
        });
    }

    /** 预加载这个单元的全部 en / zh / 对话音频，释放上一个单元的。 */
    void loadUnit(Unit u) {
        stop();
        if (pool == null) newPool();
        for (Integer id : ids.values()) pool.unload(id);
        ids.clear(); byId.clear(); ready.clear(); failed.clear();
        for (Item i : u.items) { load("en/" + i.id); load("zh/" + i.id); }
        for (Dialog d : u.dialogs) load("zh/" + d.id);
        Log.d(TAG, "loadUnit " + u.no + " clips=" + ids.size());
    }

    private void load(String p) {
        if (ids.containsKey(p)) return;
        if (!lens.containsKey(p)) { Log.w(TAG, "no length for " + p + ", not loaded"); return; }
        try {
            AssetFileDescriptor fd = ctx.getAssets().openFd(BASE + p + ".ogg");
            int id = pool.load(fd, 1);
            fd.close();
            ids.put(p, id); byId.put(id, p);
        } catch (Exception e) {
            Log.w(TAG, "cannot open " + p + ": " + e);
        }
    }

    /** 停掉当前读音和队列，按顺序播放 paths。 */
    void say(String... paths) {
        stopStream();
        h.removeCallbacksAndMessages(null);
        gen++;
        queue = paths; pos = 0; waiting = null; current = null;
        if (pool == null) { Log.w(TAG, "say after release"); finish(); return; }
        if (!busy) { busy = true; Music.duck(true); Log.d(TAG, "duck on"); }
        playCurrent(gen);
    }

    private void playCurrent(final int g) {
        if (g != gen || !busy) return;
        while (pos < queue.length) {
            String p = queue[pos];
            Integer id = ids.get(p);
            Integer len = lens.get(p);
            if (id == null || len == null || failed.contains(id)) {
                Log.w(TAG, "skip " + p);
                pos++;
                continue;
            }
            if (!ready.contains(id)) { waiting = p; Log.d(TAG, "waiting for load " + p); return; }
            current = p;
            streamId = pool.play(id, 1f, 1f, 1, 0, 1f);
            if (streamId == 0) Log.w(TAG, "play() returned 0 for " + p);
            Log.d(TAG, "play " + p + " streamId=" + streamId + " len=" + len);
            pos++;
            h.postDelayed(new Runnable() {
                @Override public void run() { if (g == gen) { current = null; playCurrent(g); } }
            }, len + (pos < queue.length ? GAP_MS : 0));
            return;
        }
        finish();
    }

    private void finish() {
        current = null; waiting = null;
        if (busy) { busy = false; Music.duck(false); Log.d(TAG, "duck off"); }
    }

    private void stopStream() {
        if (streamId != 0 && pool != null) { pool.stop(streamId); Log.d(TAG, "stop stream " + streamId); streamId = 0; }
    }

    void stop() {
        gen++;
        h.removeCallbacksAndMessages(null);
        stopStream();
        if (busy) Log.d(TAG, "stop()");
        queue = new String[0];
        finish();
    }

    boolean busy() { return busy; }

    /** 当前正在播的路径（两段之间的间隔里为 null）。 */
    String current() { return current; }

    void release() {
        stop();
        if (pool != null) { pool.release(); pool = null; }
        ids.clear(); byId.clear(); ready.clear(); failed.clear();
    }
}
