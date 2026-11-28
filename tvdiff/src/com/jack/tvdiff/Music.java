package com.jack.tvdiff;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：八音盒音色的旋律 + 柔和低音，E - A - F#m - B 走向（E 大调），104 BPM，
 * 好奇地东看看西看看的原创小曲，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 104;

    // 音名按 D 大调写，数值整体升了 2 个半音（实际是 E 大调）
    private static final int D4 = 64, E4 = 66, FS4 = 68, G4 = 69, A4 = 71, B4 = 73, CS5 = 75, D5 = 76, E5 = 78, FS5 = 80, G5 = 81, A5 = 83;
    private static final int E2 = 42, G2 = 45, A2 = 47, B2 = 49, CS3 = 51, D3 = 52, E3 = 54;

    private static final int[] MELODY = {
            A4, D5, FS5, 0, E5, D5, A4, 0,        // D
            B4, D5, G5, 0, FS5, E5, D5, 0,        // G
            G4, B4, E5, G5, FS5, E5, B4, 0,       // Em
            CS5, E5, A4, 0, CS5, D5, E5, 0,       // A
            FS5, 0, FS5, E5, D5, 0, A4, D5,       // D
            G5, 0, FS5, E5, D5, B4, G4, 0,        // G
            E5, G5, FS5, E5, CS5, E5, A4, CS5,    // Em → A
            D5, FS5, A5, 0, D5, 0, 0, 0,          // D
    };

    private static final int[] BASS = {
            D3, A2, D3, A2,  G2, D3, G2, D3,  E3, B2, E3, B2,  A2, E3, A2, CS3,
            D3, A2, D3, A2,  G2, D3, G2, B2,  E3, B2, A2, E3,  D3, A2, D3, D3,
    };

    private AudioTrack track;
    private final int frames;

    Music() {
        short[] pcm = render();
        frames = pcm.length;
        try {
            track = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            track.write(pcm, 0, pcm.length);
            track.setLoopPoints(0, frames, -1);
        } catch (Exception e) {
            track = null;
        }
    }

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

    void resume() {
        if (track == null) return;
        try { track.play(); } catch (IllegalStateException ignored) { }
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

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            bell(mix, i * eighth, eighth * 2, freq(MELODY[i] + 12), 0.10f);
        }
        for (int i = 0; i < BASS.length; i++) soft(mix, i * eighth * 2, (int) (eighth * 1.8), freq(BASS[i]), 0.11f);
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    /** 八音盒：正弦 + 一点高次泛音，敲一下就慢慢变弱。 */
    private static void bell(float[] mix, int start, int len, double f, float vol) {
        int attack = RATE * 3 / 1000;
        double step = 2 * Math.PI * f / RATE, phase = 0;
        for (int k = 0; k < len; k++) {
            int idx = (start + k) % mix.length;   // 尾音绕回开头，循环接缝更顺
            phase += step;
            double s = Math.sin(phase) + 0.22 * Math.sin(2 * phase) + 0.08 * Math.sin(3.01 * phase);
            double env = (k < attack ? k / (double) attack : 1.0) * Math.exp(-4.0 * k / len);
            mix[idx] += (float) (s * env * vol);
        }
    }

    private static void soft(float[] mix, int start, int len, double f, float vol) {
        int attack = RATE * 8 / 1000, release = Math.max(1, len / 3);
        double step = 2 * Math.PI * f / RATE, phase = 0;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            double env = k < attack ? k / (double) attack : k > len - release ? (len - k) / (double) release : 1.0;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
