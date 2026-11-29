package com.jack.tvring;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：3/4 拍旋转木马圆舞曲，旋律 + “嘭-嚓-嚓”低音，
 * A 大调 A - D - E7 - A | F#m - Bm - E7 - A 走向，150 BPM，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 150;
    private static final int OCT = 0;   // 旋律移调（半音）

    private static final int GS4 = 68, A4 = 69, B4 = 71, CS5 = 73, D5 = 74, E5 = 76, FS5 = 78, GS5 = 80, A5 = 81;
    private static final int E2 = 40, FS2 = 42, A2 = 45, B2 = 47, D3 = 50, FS3 = 54, GS3 = 56, A3 = 57, CS4 = 61, D4 = 62, E4 = 64;

    // 一格 = 八分音符，每小节 6 格（3/4 拍）
    private static final int[] MELODY = {
            E5, 0, CS5, E5, A5, 0,          // A
            FS5, 0, D5, FS5, A5, FS5,       // D
            D5, 0, B4, D5, GS5, E5,         // E7
            A5, 0, E5, 0, CS5, 0,           // A
            CS5, 0, A4, CS5, FS5, 0,        // F#m
            D5, 0, B4, D5, FS5, D5,         // Bm
            GS5, FS5, E5, D5, B4, GS4,      // E7
            A4, 0, CS5, E5, A5, 0,          // A
    };

    // 一格 = 四分音符，每小节 3 格：第一拍低音“嘭”，后两拍和弦音“嚓”
    private static final int[] BASS = {
            A2, A3, CS4,   D3, A3, D4,   E2, GS3, D4,   A2, A3, CS4,
            FS2, A3, CS4,  B2, FS3, D4,  E2, GS3, D4,  A2, A3, E4,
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
        try { if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause(); } catch (IllegalStateException ignored) { }
    }

    void release() { if (track != null) { track.release(); track = null; } }

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] render() {
        int eighth = (int) (RATE * 60.0 / BPM / 2);
        int total = eighth * MELODY.length;
        float[] mix = new float[total];
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 0.85), freq(MELODY[i] + OCT), 0.08f, false);
        }
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * (i % 3 == 0 ? 1.7 : 0.8)), freq(BASS[i]), i % 3 == 0 ? 0.14f : 0.06f, true);
        }
        short[] out = new short[total];
        for (int i = 0; i < total; i++) out[i] = (short) (Math.max(-1f, Math.min(1f, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 6 / 1000, release = Math.max(1, len / 4);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (triangle) s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            else s = (Math.sin(phase) + 0.25 * Math.sin(2 * phase) + 0.1 * Math.sin(4 * phase)) * 0.75;
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.4 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
