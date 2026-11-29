package com.jack.tvstepdraw;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 原创背景音乐：旋律 + 低音两个声部，Eb - Gm - Ab - Bb 走向，90 BPM，像八音盒一样慢慢画画的安静小曲，8 小节循环。
 * 整段合成进 AudioTrack 静态缓冲区后无限循环播放。音符用 MIDI 编号，0 = 休止。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 90;

    private static final int[] MELODY = {
            67, 70, 75, 0, 74, 75, 79, 0,
            77, 0, 74, 70, 67, 0, 70, 74,
            72, 75, 80, 0, 79, 77, 75, 72,
            74, 0, 77, 0, 70, 0, 0, 0,
            75, 79, 82, 79, 75, 0, 74, 72,
            70, 74, 79, 0, 77, 74, 70, 0,
            68, 72, 75, 80, 79, 75, 72, 70,
            74, 77, 70, 74, 75, 0, 0, 0,
    };

    private static final int[] BASS = {
            39, 46, 51, 46, 43, 50, 46, 50,
            44, 51, 48, 51, 46, 41, 46, 50,
            39, 46, 51, 46, 43, 50, 46, 50,
            44, 51, 48, 51, 46, 41, 39, 39,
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
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 1.6), freq(MELODY[i] + 0), 0.11f, false);
        }
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * 1.8), freq(BASS[i]), 0.09f, true);
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    /** 旋律：正弦加一点二次泛音，像八音盒，尾音慢慢衰减；低音：柔和的三角波。 */
    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 5 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s = triangle ? (2 / Math.PI) * Math.asin(Math.sin(phase))
                    : (Math.sin(phase) + 0.25 * Math.sin(2 * phase) + 0.08 * Math.sin(3 * phase)) * 0.8;
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release * Math.exp(-2.2 * k / (double) len);
            else env = Math.exp(-2.2 * k / (double) len);
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
