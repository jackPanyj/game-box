package com.jack.tvnote;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：音乐盒音色的旋律 + 三角波低音，降 E 大调，Eb - Cm - Ab - Bb - Gm - Cm - Ab - Bb 走向，92 BPM，
 * 轻轻柔柔的 8 小节循环（听琴声的题目里会把它压低）。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 92;
    private static final int STYLE = 1;   // 0 方波感 1 音乐盒 2 软软的长音
    private static final int BASS_STEP = 2;   // 低音每个音占几个八分音符
    private static final int BASS_SHIFT = 12;

    private static final int[] MELODY = {
            67, 0, 70, 0, 75, 0, 70, 67,
            72, 0, 75, 0, 79, 0, 75, 72,
            72, 0, 75, 0, 80, 0, 75, 72,
            74, 0, 70, 0, 65, 0, 70, 74,
            74, 0, 70, 0, 67, 0, 70, 74,
            72, 0, 67, 0, 63, 0, 67, 72,
            68, 70, 72, 0, 75, 72, 70, 0,
            74, 0, 72, 0, 70, 0, 0, 0,
    };

    private static final int[] BASS = {
            39, 46, 39, 46, 36, 43, 36, 43,
            44, 51, 44, 51, 46, 53, 46, 53,
            43, 50, 43, 50, 36, 43, 36, 43,
            44, 51, 44, 51, 46, 53, 46, 53,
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

    /** 0..1：听音乐游戏里，要听清琴声时把背景音乐压低。 */
    void volume(float v) {
        if (track == null) return;
        try { track.setVolume(v); } catch (Exception ignored) { }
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
            int len = STYLE == 0 ? (int) (eighth * 0.9) : STYLE == 1 ? eighth * 3 : eighth * 4;
            addLead(mix, i * eighth, len, freq(MELODY[i]), 0.10f);
        }
        for (int i = 0; i < BASS.length; i++) {
            addBass(mix, i * eighth * BASS_STEP, (int) (eighth * BASS_STEP * 0.92), freq(BASS[i] + BASS_SHIFT), 0.11f);
        }
        // 淡淡的回声（STYLE 2 更明显），让声音圆一点
        if (STYLE != 0) {
            int d1 = eighth * 3, d2 = eighth * 5;
            float g1 = STYLE == 2 ? 0.34f : 0.2f, g2 = STYLE == 2 ? 0.2f : 0.1f;
            float[] dry = mix.clone();
            for (int i = 0; i < total; i++) {
                float v = mix[i];
                v += g1 * dry[(i - d1 % total + total) % total];
                v += g2 * dry[(i - d2 % total + total) % total];
                mix[i] = v;
            }
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    private static void addLead(float[] mix, int start, int len, double f, float vol) {
        int attack = STYLE == 2 ? RATE * 60 / 1000 : RATE * 5 / 1000;
        int release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len; k++) {
            phase += step;
            double s, env;
            if (STYLE == 0) {
                s = (Math.sin(phase) + 0.30 * Math.sin(3 * phase) + 0.12 * Math.sin(5 * phase)) * 0.75;
                env = k < attack ? k / (double) attack : k > len - release ? (len - k) / (double) release : 1.0 - 0.35 * k / (double) len;
            } else if (STYLE == 1) {   // 音乐盒：柔和的正弦加一点高音泛音，音头清脆、慢慢衰减
                double t = k / (double) len;
                s = Math.sin(phase) + 0.35 * Math.sin(2 * phase) * Math.exp(-6 * t) + 0.12 * Math.sin(3.01 * phase) * Math.exp(-10 * t);
                env = (k < attack ? k / (double) attack : 1.0) * Math.exp(-3.4 * t);
            } else {   // 长音：慢慢淡入淡出，带一点点颤音
                double t = k / (double) len;
                double vib = 1 + 0.003 * Math.sin(2 * Math.PI * 5.2 * k / RATE);
                s = Math.sin(phase * vib) + 0.25 * Math.sin(2 * phase * vib);
                env = (k < attack ? k / (double) attack : 1.0) * Math.min(1.0, (len - k) / (double) (len / 2)) * (1.0 - 0.3 * t);
            }
            if (start + k < mix.length) mix[start + k] += (float) (s * env * vol);
        }
    }

    private static void addBass(float[] mix, int start, int len, double f, float vol) {
        int attack = RATE * 8 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            double env = k < attack ? k / (double) attack : k > len - release ? (len - k) / (double) release : 1.0 - 0.3 * k / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
