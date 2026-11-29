package com.jack.tvmonster;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的原创背景音乐，4 首短循环（旋律 + 低音）：
 * - TOWN   小镇：E 大调 E - C#m - A - B，100 BPM，暖洋洋的散步小曲，8 小节
 * - ROUTE  野外：G 大调 G - D - C - D，126 BPM，蹦蹦跳跳去探险，8 小节
 * - BATTLE 比赛：F# 小调 F#m - D - E - C#，150 BPM，有劲但不吓人，8 小节
 * - WIN    胜利：降 E 大调 Eb - Ab - Bb - Eb，120 BPM，小号味的庆祝短句，4 小节
 * 在后台线程里合成，合成好以后才能放（之前点播的会在合成完自动开始）。
 */
final class Music {
    static final int TOWN = 0, ROUTE = 1, BATTLE = 2, WIN = 3;
    private static final int RATE = 22050;

    private static final int[][] MELODY = {
            {   // TOWN
                    68, 71, 76, 0, 75, 76, 71, 0,       // E
                    76, 0, 73, 76, 80, 0, 76, 73,       // C#m
                    69, 73, 76, 0, 73, 71, 69, 0,       // A
                    66, 71, 75, 78, 0, 75, 71, 0,       // B
                    71, 76, 80, 76, 78, 0, 76, 75,      // E
                    73, 76, 80, 0, 78, 76, 73, 0,       // C#m
                    81, 0, 76, 73, 69, 73, 76, 0,       // A
                    75, 78, 71, 75, 76, 0, 0, 0,        // B → E
            },
            {   // ROUTE
                    74, 0, 71, 74, 79, 0, 74, 71,       // G
                    78, 0, 74, 78, 81, 0, 78, 74,       // D
                    72, 76, 79, 76, 72, 0, 76, 0,       // C
                    78, 0, 74, 0, 69, 74, 78, 81,       // D
                    79, 78, 79, 74, 71, 74, 79, 0,      // G
                    81, 78, 74, 78, 74, 0, 69, 0,       // D
                    72, 76, 79, 84, 79, 76, 72, 0,      // C
                    74, 78, 81, 78, 79, 0, 0, 0,        // D → G
            },
            {   // BATTLE
                    66, 69, 73, 78, 0, 73, 69, 73,      // F#m
                    74, 0, 78, 74, 69, 74, 78, 81,      // D
                    76, 68, 71, 76, 80, 0, 76, 71,      // E
                    73, 77, 80, 77, 73, 0, 68, 0,       // C#
                    78, 76, 73, 69, 78, 0, 81, 0,       // F#m
                    78, 0, 74, 78, 81, 78, 74, 0,       // D
                    80, 78, 76, 71, 76, 80, 83, 0,      // E
                    77, 80, 73, 77, 80, 0, 0, 0,        // C#
            },
            {   // WIN
                    75, 79, 82, 0, 79, 0, 75, 0,        // Eb
                    68, 72, 75, 80, 0, 75, 72, 0,       // Ab
                    74, 77, 82, 77, 74, 77, 79, 0,      // Bb
                    79, 0, 82, 0, 87, 0, 0, 0,          // Eb
            },
    };
    private static final int[][] BASS = {
            {40, 47, 40, 47, 49, 44, 49, 44, 45, 40, 45, 40, 47, 42, 47, 42,
                    40, 47, 40, 47, 49, 44, 49, 44, 45, 40, 45, 40, 47, 47, 40, 40},
            {43, 50, 43, 50, 50, 45, 50, 45, 48, 43, 48, 43, 50, 45, 50, 45,
                    43, 50, 43, 50, 50, 45, 50, 45, 48, 43, 48, 43, 50, 45, 43, 43},
            {42, 54, 42, 54, 38, 50, 38, 50, 40, 52, 40, 52, 49, 44, 49, 44,
                    42, 54, 42, 54, 38, 50, 38, 50, 40, 52, 40, 52, 49, 44, 49, 44},
            {39, 46, 39, 46, 44, 51, 44, 51, 46, 41, 46, 41, 39, 46, 39, 39},
    };
    private static final double[] BPM = {100, 126, 150, 120};
    private static final float[] MEL_VOL = {0.075f, 0.08f, 0.075f, 0.085f};

    private final AudioTrack[] tracks = new AudioTrack[4];
    private final int[] frames = new int[4];
    private volatile boolean ready, released;
    private int want = -1, playing = -1;
    private boolean paused = true;

    Music() {
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < 4 && !released; i++) {
                    short[] pcm = render(i);
                    frames[i] = pcm.length;
                    tracks[i] = build(pcm);
                }
                synchronized (Music.this) {
                    ready = true;
                    if (released) { releaseTracks(); return; }
                    if (want >= 0 && !paused) start(want);
                }
            }
        }, "music");
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    /** 放某一首；已经在放就不动，换歌从头放。 */
    synchronized void play(int id) {
        want = id;
        paused = false;
        if (!ready) return;
        if (playing == id) { resumeTrack(); return; }
        start(id);
    }

    synchronized void pause() {
        paused = true;
        if (!ready || playing < 0 || tracks[playing] == null) return;
        try { if (tracks[playing].getPlayState() == AudioTrack.PLAYSTATE_PLAYING) tracks[playing].pause(); } catch (IllegalStateException ignored) { }
    }

    synchronized void resume() {
        if (want < 0) return;
        paused = false;
        if (!ready) return;
        if (playing == want) resumeTrack(); else start(want);
    }

    synchronized void release() {
        released = true;
        if (ready) releaseTracks();
    }

    private void releaseTracks() {
        for (int i = 0; i < 4; i++) if (tracks[i] != null) { tracks[i].release(); tracks[i] = null; }
    }

    private void resumeTrack() {
        AudioTrack t = tracks[playing];
        if (t == null) return;
        try { t.play(); } catch (IllegalStateException ignored) { }
    }

    private void start(int id) {
        if (playing >= 0 && tracks[playing] != null) {
            try { if (tracks[playing].getPlayState() == AudioTrack.PLAYSTATE_PLAYING) tracks[playing].pause(); } catch (IllegalStateException ignored) { }
        }
        playing = id;
        AudioTrack t = tracks[id];
        if (t == null) return;
        try {
            t.stop();
            t.reloadStaticData();
            t.setLoopPoints(0, frames[id], -1);
            t.play();
        } catch (IllegalStateException ignored) {
        }
    }

    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render(int song) {
        int[] mel = MELODY[song], bass = BASS[song];
        int eighth = (int) (RATE * 60.0 / BPM[song] / 2);
        int total = eighth * mel.length;
        float[] mix = new float[total];
        for (int i = 0; i < mel.length; i++) {
            if (mel[i] == 0) continue;
            // 后面跟着休止的音拖长一点，听起来更圆润
            int len = (int) (eighth * (i + 1 < mel.length && mel[i + 1] == 0 ? 1.7 : 0.9));
            addNote(mix, i * eighth, len, freq(mel[i]), MEL_VOL[song], song == BATTLE ? 1 : 0);
        }
        for (int i = 0; i < bass.length; i++) addNote(mix, i * eighth * 2, (int) (eighth * 1.8), freq(bass[i]), 0.12f, 2);
        if (song == BATTLE || song == ROUTE) {   // 轻轻的沙锤节拍
            java.util.Random rnd = new java.util.Random(song);
            for (int i = 0; i < mel.length; i++) {
                int start = i * eighth, len = eighth / 4;
                float vol = i % 2 == 0 ? 0.03f : 0.018f;
                for (int k = 0; k < len && start + k < total; k++)
                    mix[start + k] += (float) ((rnd.nextDouble() * 2 - 1) * vol * (1 - k / (double) len));
            }
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    /** voice：0 柔和方波感，1 更亮一点的脉冲感，2 三角波低音。 */
    private static void addNote(float[] mix, int start, int len, double f, float vol, int voice) {
        int attack = RATE * 6 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (voice == 2) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else if (voice == 1) s = (Math.sin(phase) + 0.45 * Math.sin(2 * phase) + 0.2 * Math.sin(3 * phase)) * 0.65;
            else s = (Math.sin(phase) + 0.30 * Math.sin(3 * phase) + 0.12 * Math.sin(5 * phase)) * 0.75;
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.35 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
