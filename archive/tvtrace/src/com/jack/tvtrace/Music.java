package com.jack.tvtrace;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的原创背景音乐：旋律 + 低音，8 小节循环。
 * A 小调 Am - Dm - G - C - F - Dm - E - Am，八音盒音色，安静专心。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 72;
    /** 旋律音色：0 = 柔和正弦带回声，1 = 拨弦感（衰减快），2 = 八音盒（正弦 + 高八度泛音）。 */
    private static final int TIMBRE = 2;

    // 旋律：每格一个八分音符（MIDI 音高，0 = 休止），8 小节 × 8 格
    private static final int[] MELODY = {
            76, 0, 72, 0, 69, 0, 72, 0,
            77, 0, 74, 0, 69, 0, 74, 0,
            74, 0, 71, 0, 67, 0, 71, 74,
            72, 0, 0, 0, 76, 0, 0, 0,
            69, 72, 77, 0, 76, 0, 74, 0,
            74, 0, 77, 0, 81, 0, 77, 0,
            80, 0, 76, 0, 71, 0, 74, 0,
            72, 0, 71, 0, 69, 0, 0, 0,
    };
    // 低音：每拍一个音，8 小节 × 4 拍
    private static final int[] BASS = {
            45, 52, 57, 52,
            50, 57, 53, 57,
            43, 50, 55, 50,
            48, 55, 52, 55,
            41, 48, 53, 48,
            50, 57, 53, 57,
            40, 47, 52, 47,
            45, 52, 45, 45,
    };

    private AudioTrack track;
    private final int frames;

    Music() {
        short[] pcm = render();
        frames = pcm.length;
        try {
            track = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            track.write(pcm, 0, pcm.length);
            track.setLoopPoints(0, frames, -1);
        } catch (Exception e) {
            track = null;   // 拿不到音频资源时不放音乐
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
            int len = TIMBRE == 1 ? (int) (eighth * 1.4) : (int) (eighth * 1.9);
            addNote(mix, i * eighth, len, freq(MELODY[i]), 0.075f, TIMBRE);
            if (TIMBRE == 0) addNote(mix, i * eighth + eighth * 3, len, freq(MELODY[i]), 0.022f, 0);   // 轻轻的回声
        }
        for (int i = 0; i < BASS.length; i++) addNote(mix, i * eighth * 2, (int) (eighth * 1.85), freq(BASS[i]), 0.1f, 9);
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    /** 超出结尾的部分绕回开头，循环接缝处听不出断。 */
    private static void addNote(float[] mix, int start, int len, double f, float vol, int kind) {
        int attack = RATE * (kind == 1 ? 3 : 8) / 1000, release = Math.max(1, len / 3);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len; k++) {
            phase += step;
            double s;
            if (kind == 9) s = (2 / Math.PI) * Math.asin(Math.sin(phase));                 // 低音：三角波
            else if (kind == 1) s = Math.sin(phase) * 0.8 + 0.25 * Math.sin(2 * phase) + 0.1 * Math.sin(3 * phase);
            else if (kind == 2) s = Math.sin(phase) * 0.8 + 0.22 * Math.sin(2 * phase) + 0.08 * Math.sin(4 * phase);
            else s = Math.sin(phase) * 0.9 + 0.12 * Math.sin(2 * phase);
            double t = k / (double) len, env;
            if (k < attack) env = k / (double) attack;
            else if (kind == 1 || kind == 2) env = Math.exp(-(kind == 1 ? 4.5 : 3.2) * t);
            else env = 1.0 - 0.4 * t;
            if (k > len - release) env *= (len - k) / (double) release;
            mix[(start + k) % mix.length] += (float) (s * env * vol);
        }
    }
}
