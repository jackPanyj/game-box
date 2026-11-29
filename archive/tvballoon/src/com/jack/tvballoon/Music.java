package com.jack.tvballoon;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：旋律 + 低音两个声部，E 大调 E - B - C#m - A 走向，
 * 128 BPM，像游乐场里叮叮当当的原创小曲，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 128;
    private static final int OCT = 0;   // 旋律移调（半音）

    private static final int E4 = 64, FS4 = 66, GS4 = 68, A4 = 69, B4 = 71, CS5 = 73, DS5 = 75, E5 = 76, FS5 = 78, GS5 = 80, B5 = 83;
    private static final int A1 = 33, B1 = 35, CS2 = 37, DS2 = 39, E2 = 40, FS2 = 42, GS2 = 44, B2 = 47;

    // 一格 = 八分音符，每小节 8 格
    private static final int[] MELODY = {
            E4, GS4, B4, E5, 0, B4, GS4, B4,      // E
            DS5, 0, B4, FS4, B4, DS5, FS5, 0,     // B
            E5, CS5, GS4, CS5, E5, 0, GS5, E5,    // C#m
            CS5, 0, A4, CS5, E5, CS5, A4, 0,      // A
            B4, B4, GS4, E4, GS4, B4, E5, 0,      // E
            FS5, DS5, B4, 0, DS5, FS5, B5, 0,     // B
            GS5, E5, CS5, E5, GS5, 0, CS5, 0,     // C#m
            A4, CS5, E5, A4, B4, DS5, E5, 0,      // A → E
    };

    // 一格 = 四分音符，每小节 4 格
    private static final int[] BASS = {
            E2, B2, GS2, B2,  B1, FS2, DS2, FS2,  CS2, GS2, E2, GS2,  A1, E2, CS2, E2,
            E2, B2, GS2, B2,  B1, FS2, DS2, FS2,  CS2, GS2, E2, GS2,  A1, E2, B1, E2,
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
            addNote(mix, i * eighth * 2, (int) (eighth * (i % 2 == 0 ? 1.5 : 1.0)), freq(BASS[i]), i % 2 == 0 ? 0.13f : 0.09f, true);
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
