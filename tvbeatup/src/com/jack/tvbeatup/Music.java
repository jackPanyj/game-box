package com.jack.tvbeatup;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：旋律 + 跳动的八分音符低音 + 轻轻的反拍沙锤，
 * D 小调 Dm - C - Bb - A 走向（下行四音），122 BPM，有点放克味的打扫小曲，8 小节循环。
 * 打大机器人时稍微加快一点。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 122;

    // MIDI 音高，八分音符一格，0 = 休止
    private static final int[] MELODY = {
            74, 0, 77, 74, 0, 69, 72, 74,      // Dm
            76, 0, 72, 67, 76, 79, 0, 76,      // C
            77, 0, 74, 70, 0, 74, 77, 79,      // Bb
            76, 0, 73, 69, 73, 76, 0, 0,       // A
            81, 0, 79, 77, 74, 0, 77, 81,      // Dm
            79, 0, 76, 72, 0, 76, 79, 0,       // C
            77, 79, 77, 74, 70, 0, 74, 77,     // Bb
            76, 0, 73, 0, 69, 73, 76, 0,       // A
    };

    // 低音：八分音符，八度跳来跳去的放克走法
    private static final int[] BASS = {
            38, 0, 50, 38, 0, 45, 50, 0,
            36, 0, 48, 36, 0, 43, 48, 0,
            34, 0, 46, 34, 0, 41, 46, 0,
            33, 0, 45, 33, 0, 40, 45, 0,
            38, 0, 50, 38, 0, 45, 50, 48,
            36, 0, 48, 36, 0, 43, 48, 46,
            34, 0, 46, 34, 41, 0, 46, 0,
            33, 45, 33, 45, 40, 43, 44, 45,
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

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 0.8), freq(MELODY[i]), 0.08f, false);
        }
        for (int i = 0; i < BASS.length; i++) {
            if (BASS[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 0.75), freq(BASS[i]), 0.13f, true);
        }
        // 反拍沙锤：很短的柔和噪声
        java.util.Random rnd = new java.util.Random(7);
        int hat = RATE * 25 / 1000;
        for (int i = 1; i < MELODY.length; i += 2) {
            double lp = 0;
            for (int k = 0; k < hat && i * eighth + k < total; k++) {
                lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.6;
                mix[i * eighth + k] += (float) (lp * 0.05 * Math.exp(-5.0 * k / hat));
            }
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 5 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (triangle) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else s = (Math.sin(phase) + 0.25 * Math.sin(2 * phase) + 0.1 * Math.sin(3 * phase)) * 0.75;
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.4 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
