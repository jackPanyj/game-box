package com.jack.tvcarrot;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：旋律 + 低音两个声部，F 大调 F - Bb - C - F / Dm - Bb - C - F，144 BPM，
 * 像菜园里一蹦一跳的乡村小调，低音根音五音来回跳，8 小节循环。整段合成进 AudioTrack 静态缓冲区后无限循环播放。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 144;

    private static final int F4 = 65, G4 = 67, A4 = 69, BB4 = 70, C5 = 72, D5 = 74, E5 = 76, F5 = 77, G5 = 79, A5 = 81;
    private static final int F2 = 41, G2 = 43, A2 = 45, BB2 = 46, C3 = 48, D3 = 50, E3 = 52, F3 = 53;

    private static final int[] MELODY = {
            C5, A4, C5, F5, E5, F5, A5, 0,          // F
            G5, F5, D5, BB4, D5, 0, F5, 0,          // Bb
            E5, G5, E5, C5, G4, C5, E5, G5,         // C
            F5, 0, C5, A4, F4, 0, 0, 0,             // F
            D5, F5, A5, F5, D5, F5, A5, 0,          // Dm
            BB4, D5, F5, D5, G5, F5, D5, BB4,       // Bb
            C5, E5, G5, 0, A5, G5, E5, C5,          // C
            F5, A5, F5, C5, F5, 0, 0, 0,            // F
    };

    private static final int[] BASS = {
            F2, C3, F2, C3,  BB2, F3, BB2, F3,  C3, G2, C3, G2,  F2, C3, A2, C3,
            D3, A2, D3, A2,  BB2, F3, BB2, D3,  C3, G2, C3, E3,  F2, C3, F2, F2,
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

    /** 0~1 音量（用来在小动物唱歌时把背景音乐压低）。 */
    void setVolume(float v) {
        if (track == null) return;
        try { track.setVolume(v); } catch (Exception ignored) { }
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
            addNote(mix, i * eighth, (int) (eighth * 0.9), freq(MELODY[i]), 0.075f, false);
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
                s = Math.sin(phase) + 0.45 * Math.sin(2 * phase) * Math.exp(-6.0 * k / RATE) + 0.18 * Math.sin(3 * phase);
                s *= 0.7;
            }
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.35 * (k - attack) / (double) len;   // 稍微衰减，听起来不刺耳
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
