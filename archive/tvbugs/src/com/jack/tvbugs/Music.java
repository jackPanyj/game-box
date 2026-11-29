package com.jack.tvbugs;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的原创背景音乐：跳跳的短音旋律 + “嘭-恰”低音，G - E7 - Am - D7 - G - C - D7 - G 走向，
 * 134 BPM，像野餐时蹦蹦跳跳的小曲，8 小节循环。最后 10 秒稍微加快。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 134;

    private static final int FS4 = 66, G4 = 67, GS4 = 68, A4 = 69, B4 = 71, C5 = 72, D5 = 74, E5 = 76, FS5 = 78, G5 = 79, A5 = 81, B5 = 83;
    private static final int E2 = 40, FS2 = 42, G2 = 43, GS2 = 44, A2 = 45, B2 = 47, C3 = 48, D3 = 50, E3 = 52;

    private static final int[] MELODY = {
            D5, 0, B4, D5, G5, 0, D5, 0,         // G
            E5, GS4, B4, E5, D5, 0, B4, GS4,     // E7
            A4, C5, E5, 0, A5, 0, G5, E5,        // Am
            FS5, 0, D5, A4, C5, 0, A4, FS4,      // D7
            G5, 0, B4, D5, G5, A5, B5, 0,        // G
            A5, G5, E5, C5, E5, 0, G5, 0,        // C
            FS5, A5, FS5, D5, C5, A4, FS4, A4,   // D7
            G4, 0, B4, D5, G5, 0, 0, 0,          // G
    };

    /** 每拍一个低音。 */
    private static final int[] BASS = {
            G2, D3, G2, D3,   E2, B2, E2, GS2,   A2, E3, A2, E3,   D3, A2, FS2, A2,
            G2, D3, G2, D3,   C3, G2, C3, G2,    D3, C3, B2, A2,   G2, B2, D3, G2,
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

    /** 从头开始放（新的一局）。 */
    void restart() {
        if (track == null) return;
        try {
            if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause();
            track.stop();
            track.reloadStaticData();
            track.setLoopPoints(0, frames, -1);
            track.setPlaybackRate(RATE);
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

    void setSpeed(float speed) {
        if (track == null) return;
        try { track.setPlaybackRate((int) (RATE * speed)); } catch (Exception ignored) { }
    }

    void release() {
        if (track != null) { track.release(); track = null; }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];
        // 旋律：短促跳跃的音头，像小虫子蹦蹦跳跳
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 0.6), freq(MELODY[i]), 0.1f, false);
        }
        // 低音：每拍一下，“嘭-恰”
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * (i % 2 == 0 ? 1.5 : 0.8)), freq(BASS[i]), i % 2 == 0 ? 0.14f : 0.09f, true);
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 5 / 1000, release = Math.max(1, len / 3);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (triangle) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else {
                // 脉冲感的音色：基音 + 偶次、奇次谐波各一点
                s = Math.sin(phase) + 0.25 * Math.sin(2 * phase) + 0.18 * Math.sin(3 * phase);
                s *= 0.75;
            }
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.45 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
