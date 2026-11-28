package com.jack.tvtankrpg;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 四段原创 8 小节循环曲（旋律 + 低音，代码合成，后台线程里生成）：
 * 村镇：G - Em - C - D - G - Bm - C/Am - D，100 拍，悠闲；
 * 野外：D - C - G - D - D - C - G - A（米索利底亚），128 拍，出发冒险；
 * 战斗：Am - F - G - E - Am - F - Dm - E，152 拍，紧张又活泼；
 * 悬赏怪：Cm - Ab - Bb - G - Cm - Ab - Fm - G，164 拍，更有气势。
 */
final class Music {
    static final int TOWN = 0, FIELD = 1, BATTLE = 2, BOSS = 3;
    private static final int RATE = 16000;   // 16k 足够 8-bit 风格，省下音频共享内存（同时只留一首曲子的缓冲）
    private static final int[] BPM = {100, 128, 152, 164};

    private static final int[][] MELODY = {
            {71, 0, 74, 0, 79, 78, 74, 0, 76, 0, 67, 71, 76, 74, 71, 0, 72, 76, 79, 76, 72, 0, 74, 76, 78, 0, 74, 69, 66, 69, 74, 0,
                    79, 0, 71, 74, 79, 78, 79, 0, 78, 74, 71, 74, 78, 0, 76, 74, 76, 72, 67, 72, 76, 72, 69, 72, 74, 78, 81, 78, 79, 0, 0, 0},
            {74, 0, 74, 78, 81, 0, 78, 74, 72, 0, 76, 79, 76, 72, 67, 0, 71, 74, 79, 0, 74, 71, 67, 71, 69, 0, 74, 0, 78, 76, 74, 0,
                    81, 0, 81, 78, 74, 78, 81, 83, 84, 0, 79, 76, 72, 76, 79, 0, 79, 78, 79, 74, 71, 74, 79, 81, 76, 0, 73, 76, 81, 0, 0, 0},
            {81, 76, 72, 76, 81, 0, 79, 81, 77, 72, 69, 72, 77, 0, 76, 77, 79, 74, 71, 74, 79, 0, 77, 76, 76, 0, 80, 0, 83, 0, 80, 76,
                    69, 72, 76, 81, 84, 81, 76, 72, 77, 81, 84, 81, 77, 72, 77, 81, 74, 77, 81, 77, 74, 69, 74, 77, 76, 80, 83, 80, 76, 0, 76, 0},
            {72, 75, 79, 75, 84, 0, 79, 75, 72, 75, 80, 75, 84, 0, 80, 75, 74, 77, 82, 77, 86, 0, 82, 77, 79, 0, 74, 0, 71, 74, 79, 83,
                    84, 0, 84, 82, 79, 75, 79, 84, 80, 0, 80, 79, 75, 72, 75, 80, 77, 80, 84, 80, 77, 72, 77, 80, 79, 83, 86, 83, 79, 0, 79, 0},
    };
    private static final int[][] BASS = {
            {43, 50, 47, 50, 40, 47, 43, 47, 48, 55, 52, 55, 50, 45, 42, 45, 43, 50, 47, 50, 47, 54, 50, 54, 48, 55, 45, 52, 50, 45, 43, 43},
            {38, 45, 50, 45, 36, 43, 48, 43, 43, 47, 50, 47, 38, 45, 50, 45, 38, 45, 50, 45, 36, 43, 48, 43, 43, 47, 50, 47, 45, 49, 52, 49},
            {45, 57, 45, 57, 41, 53, 41, 53, 43, 55, 43, 55, 40, 52, 40, 52, 45, 57, 45, 57, 41, 53, 41, 53, 38, 50, 38, 50, 40, 52, 44, 52},
            {36, 48, 36, 48, 44, 51, 44, 51, 46, 53, 46, 53, 43, 50, 43, 50, 36, 48, 43, 48, 44, 51, 44, 51, 41, 48, 41, 48, 43, 50, 47, 50},
    };

    private final short[][] pcm = new short[4][];
    private AudioTrack track;          // 同一时间只建一首曲子的 AudioTrack，换曲时释放旧的
    private int trackId = -1, want = -1;
    private boolean paused = true, playing, released;

    Music() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < 4; i++) {
                    short[] p = render(i);
                    synchronized (Music.this) {
                        if (released) return;
                        pcm[i] = p;
                        if (want == i && !paused && !playing) start(i);
                    }
                }
            }
        }, "music");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** 换一首（同一首就接着放）。 */
    synchronized void play(int id) {
        paused = false;
        if (id == want && trackId == id && track != null) {
            try { track.play(); playing = true; } catch (IllegalStateException ignored) { }
            return;
        }
        want = id;
        if (pcm[id] != null) start(id);
        else stopCurrent();
    }

    synchronized void pause() {
        paused = true;
        if (track != null) {
            try { if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause(); } catch (IllegalStateException ignored) { }
        }
        playing = false;
    }

    synchronized void release() {
        released = true;
        if (track != null) { track.release(); track = null; }
        trackId = -1; playing = false;
    }

    private void stopCurrent() {
        if (track != null) {
            try { track.pause(); track.stop(); } catch (IllegalStateException ignored) { }
        }
        playing = false;
    }

    private void start(int id) {
        if (released) return;
        try {
            if (trackId != id || track == null) {
                if (track != null) { track.release(); track = null; }
                trackId = -1;
                short[] p = pcm[id];
                track = new AudioTrack(
                        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                        new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                        p.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
                track.write(p, 0, p.length);
                trackId = id;
            } else {
                track.stop();
                track.reloadStaticData();
            }
            track.setLoopPoints(0, pcm[id].length, -1);
            track.play();
            playing = true;
        } catch (Exception e) {
            if (track != null) track.release();
            track = null; trackId = -1; playing = false;   // 拿不到音频资源就不放
        }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render(int id) {
        int eighth = (int) (RATE * 60.0 / BPM[id] / 2);
        int[] mel = MELODY[id], bass = BASS[id];
        int total = eighth * mel.length;
        float[] mix = new float[total];
        float mv = id == TOWN ? 0.07f : 0.075f;
        for (int i = 0; i < mel.length; i++) {
            if (mel[i] == 0) continue;
            int len = (int) (eighth * (i + 1 < mel.length && mel[i + 1] == 0 ? 1.7 : 0.9));
            addNote(mix, i * eighth, len, freq(mel[i]), mv, id == TOWN ? 0 : 1);
        }
        for (int i = 0; i < bass.length; i++) {
            if (id >= BATTLE) {   // 战斗曲低音弹八分音符，更有劲
                addNote(mix, i * eighth * 2, (int) (eighth * 0.85), freq(bass[i]), 0.11f, 2);
                addNote(mix, i * eighth * 2 + eighth, (int) (eighth * 0.85), freq(bass[i]), 0.08f, 2);
            } else addNote(mix, i * eighth * 2, (int) (eighth * 1.8), freq(bass[i]), 0.11f, 2);
        }
        if (id >= FIELD) {   // 轻轻的小鼓：每拍一下噪声
            java.util.Random r = new java.util.Random(id);
            for (int b = 0; b < mel.length / 2; b++) {
                int st = b * eighth * 2, len = RATE / 30;
                float v = b % 2 == 1 ? 0.05f : 0.03f;
                for (int k = 0; k < len && st + k < total; k++) mix[st + k] += (float) ((r.nextDouble() * 2 - 1) * v * Math.exp(-6.0 * k / len));
            }
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    /** wave：0 柔和正弦（村镇） 1 带一点奇次谐波  2 三角波（低音）。 */
    private static void addNote(float[] mix, int start, int len, double f, float vol, int wave) {
        int attack = RATE * 6 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (wave == 2) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else if (wave == 1) s = (Math.sin(phase) + 0.28 * Math.sin(3 * phase) + 0.1 * Math.sin(5 * phase)) * 0.76;
            else s = Math.sin(phase) * 0.9 + 0.12 * Math.sin(2 * phase);
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.35 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
