package com.jack.tvcafe;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：旋律 + 低音两个声部，C - A7 - Dm - G7 走向，124 BPM 摇摆节奏、走路低音，像小餐厅里叮叮当当忙碌的原创爵士小曲，8 小节循环。
 * 整段合成进 AudioTrack 静态缓冲区后无限循环播放。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 124;
    private static final boolean SWING = true;

    private static final int[] MELODY = {
            76, 79, 76, 72, 74, 76, 79, 0,   // C
            73, 76, 79, 76, 81, 0, 79, 76,   // A7
            77, 0, 74, 77, 81, 77, 74, 69,   // Dm
            71, 74, 77, 74, 79, 77, 74, 71,   // G7
            72, 0, 76, 79, 72, 76, 79, 81,   // C
            79, 76, 73, 69, 70, 73, 76, 0,   // A7
            74, 77, 81, 77, 76, 74, 72, 69,   // Dm
            71, 74, 77, 71, 72, 0, 0, 0,   // G7 → C
    };

    private static final int[] BASS = {
            48, 52, 55, 57, 45, 49, 52, 55, 50, 53, 57, 53, 43, 47, 50, 53,
            48, 52, 55, 52, 45, 49, 52, 49, 50, 53, 57, 50, 43, 47, 48, 48,
    };

    private AudioTrack track;
    private final int frames;

    Music() {
        short[] pcm = render();
        frames = pcm.length;
        try {
            track = new AudioTrack(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    new AudioFormat.Builder()
                            .setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            track.write(pcm, 0, pcm.length);
            track.setLoopPoints(0, frames, -1);
        } catch (Exception e) {
            track = null;   // 拿不到音频资源时不放音乐
        }
    }

    /** 从头开始放。 */
    void restart() {
        if (track == null) return;
        try {
            if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause();
            track.stop();
            track.reloadStaticData();
            track.setLoopPoints(0, frames, -1);
            track.play();
        } catch (IllegalStateException ignored) {
        }
    }

    /** 暂停后继续。 */
    void resume() {
        if (track == null) return;
        try { track.play(); } catch (IllegalStateException ignored) { }
    }

    boolean playing() {
        try { return track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING; } catch (Exception e) { return false; }
    }

    void pause() {
        if (track == null) return;
        try {
            if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause();
        } catch (IllegalStateException ignored) {
        }
    }

    void release() {
        if (track != null) { track.release(); track = null; }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) {
        return 440.0 * Math.pow(2, (midi - 69) / 12.0);
    }

    /** 第 i 个八分音符的起点；摇摆节奏时前长后短（2:1）。 */
    private static int at(int i, int eighth) {
        if (!SWING) return i * eighth;
        return (i / 2) * eighth * 2 + (i % 2 == 1 ? eighth * 4 / 3 : 0);
    }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            int len = SWING && i % 2 == 0 ? (int) (eighth * 1.2) : (int) (eighth * 0.85);
            addNote(mix, at(i, eighth), len, freq(MELODY[i] + 0), 0.1f, 3);
        }
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * 1.7), freq(BASS[i]), 0.12f, 0);
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    /** kind：0 = 三角波低音，1 = 八音盒（正弦 + 泛音，衰减快），2 = 柔和方波，3 = 电钢琴感。 */
    private static void addNote(float[] mix, int start, int len, double f, float vol, int kind) {
        int attack = RATE * 6 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s, env;
            if (kind == 0) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else if (kind == 1) s = Math.sin(phase) * 0.8 + Math.sin(2 * phase) * 0.15 + Math.sin(4 * phase) * 0.05;
            else if (kind == 2) s = (Math.sin(phase) + 0.30 * Math.sin(3 * phase) + 0.12 * Math.sin(5 * phase)) * 0.75;
            else s = Math.sin(phase) * 0.75 + Math.sin(2 * phase) * 0.2 * Math.exp(-k / (double) RATE * 8);
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = kind == 1 ? Math.exp(-2.2 * (k - attack) / (double) len) : 1.0 - 0.35 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
