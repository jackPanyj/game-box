package com.jack.tvjigsaw;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：八音盒音色的旋律 + 柔和低音，Ab - Cm - Db - Eb 走向（降 A 大调），96 BPM，
 * 慢慢拼、不着急的原创小曲，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 96;

    // 音名按 G 大调写，数值整体升了 1 个半音（实际是降 A 大调）
    private static final int D4 = 63, E4 = 65, FS4 = 67, G4 = 68, A4 = 70, B4 = 72, C5 = 73, D5 = 75, E5 = 77, FS5 = 79, G5 = 80;
    private static final int G2 = 44, A2 = 46, B2 = 48, C3 = 49, D3 = 51, FS3 = 55, G3 = 56;

    private static final int[] MELODY = {
            G4, 0, B4, D5, G5, 0, D5, B4,         // G
            FS4, B4, D5, 0, FS5, E5, D5, 0,       // Bm
            E5, 0, C5, E5, G5, E5, C5, 0,         // C
            D5, FS5, A4, 0, D5, E5, FS5, 0,       // D
            G5, FS5, E5, D5, B4, 0, G4, B4,       // G
            D5, 0, B4, FS4, B4, D5, FS5, 0,       // Bm
            E5, G5, E5, C5, A4, C5, FS5, A4,      // C → D
            G4, B4, D5, G5, 0, 0, 0, 0,           // G
    };

    private static final int[] BASS = {
            G2, D3, G3, D3,  B2, FS3, B2, FS3,  C3, G3, C3, G2,  D3, A2, D3, FS3,
            G2, D3, G3, D3,  B2, FS3, B2, D3,  C3, G2, D3, A2,  G2, D3, G2, G2,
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
