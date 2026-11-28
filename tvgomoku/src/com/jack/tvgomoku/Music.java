package com.jack.tvgomoku;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创 8-bit 风格背景音乐：旋律 + 低音两个声部，Em - Am - D - G 走向，
 * 旋律只用 E G A B D 五声音阶，安安静静的原创小曲，适合下棋动脑，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 84;

    private static final int E4 = 64, G4 = 67, A4 = 69, B4 = 71, D5 = 74, E5 = 76, G5 = 79;
    private static final int E2 = 40, G2 = 43, A2 = 45, B2 = 47, D3 = 50, E3 = 52;

    private static final int[] MELODY = {
            B4, 0, E5, D5, B4, A4, B4, 0,       // Em
            A4, 0, B4, D5, E5, 0, D5, B4,       // Am
            D5, 0, E5, D5, A4, 0, B4, A4,       // D
            G4, A4, B4, 0, D5, 0, 0, 0,         // G
            E5, 0, G5, E5, D5, 0, B4, D5,       // Em
            E5, 0, A4, B4, D5, E5, D5, 0,       // Am
            D5, E5, D5, B4, A4, 0, G4, A4,      // D
            B4, 0, A4, G4, E4, 0, 0, 0,         // Em
    };

    private static final int[] BASS = {
            E2, B2, E2, B2,  A2, E3, A2, E3,  D3, A2, D3, A2,  G2, D3, G2, D3,
            E2, B2, E2, B2,  A2, E3, A2, E3,  D3, A2, D3, A2,  E2, B2, E2, E2,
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

    /** 暂停后继续。 */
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

    /** 1.0 = 原速。 */
    void setSpeed(float speed) {
        if (track == null) return;
        try { track.setPlaybackRate((int) (RATE * speed)); } catch (Exception ignored) { }
    }

    void release() {
        if (track != null) { track.release(); track = null; }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) {
        return 440.0 * Math.pow(2, (midi - 69) / 12.0);
    }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];

        // 旋律：带少量奇次谐波的柔和方波感，音头清楚、尾音收掉
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 0.9), freq(MELODY[i]), 0.085f, false);
        }
        // 低音：三角波，每拍一个音
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * 1.8), freq(BASS[i]), 0.12f, true);
        }

        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 6 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (triangle) {
                s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            } else {
                s = Math.sin(phase) + 0.30 * Math.sin(3 * phase) + 0.12 * Math.sin(5 * phase);
                s *= 0.75;
            }
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.35 * (k - attack) / (double) len;   // 稍微衰减，听起来不刺耳
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
