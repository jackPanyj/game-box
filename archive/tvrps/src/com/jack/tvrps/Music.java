package com.jack.tvrps;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码合成的原创背景音乐：旋律 + 低音两个声部，G 大调 G - E7 - Am - D7 走向（有点拉格泰姆的切分味），
 * 132 BPM，蹦蹦跳跳像在比划手势的原创小曲，8 小节循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 132;
    private static final int OCT = 0;   // 旋律移调（半音）

    private static final int GS4 = 68, A4 = 69, B4 = 71, C5 = 72, D5 = 74, E5 = 76, FS5 = 78, G5 = 79, A5 = 81, FS4 = 66, G4 = 67;
    private static final int E2 = 40, FS2 = 42, G2 = 43, GS2 = 44, A2 = 45, B2 = 47, C3 = 48, D3 = 50, E3 = 52, D2 = 38;

    // 一格 = 八分音符，每小节 8 格
    private static final int[] MELODY = {
            B4, D5, 0, D5, E5, D5, B4, 0,        // G
            GS4, B4, 0, D5, E5, 0, D5, B4,       // E7
            C5, 0, E5, C5, A4, C5, E5, 0,        // Am
            D5, FS5, E5, D5, C5, A4, FS4, 0,     // D7
            G5, 0, D5, 0, B4, D5, G5, 0,         // G
            E5, GS4, B4, E5, D5, 0, B4, 0,       // E7
            A4, C5, E5, A5, G5, E5, C5, 0,       // Am
            FS5, E5, D5, C5, B4, A4, G4, 0,      // D7 → G
    };

    // 一格 = 四分音符，每小节 4 格
    private static final int[] BASS = {
            G2, D3, B2, D3,  E2, B2, GS2, B2,  A2, E3, C3, E3,  D2, A2, FS2, A2,
            G2, D3, B2, D3,  E2, B2, GS2, B2,  A2, E3, C3, E3,  D3, FS2, G2, G2,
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
