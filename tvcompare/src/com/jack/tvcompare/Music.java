package com.jack.tvcompare;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 用代码合成的原创背景音乐：旋律 + 低音，8 小节循环（和弦走向见下面的 ROOT 和 MINOR）。 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 120;

    /** 每小节一个和弦：低音根音（MIDI）、是不是小三和弦、旋律的节奏图案（数字 0~4 = 和弦音，. = 休止）。 */
    private static final int[] ROOT = {48,43,45,41,48,43,41,43};
    private static final boolean[] MINOR = {false,false,true,false,false,false,false,false};
    private static final String[] PAT = {"0.2.4.3.","1.0.2.1.","2.1.0.1.","3.4.3.2.","4.2.0.2.","3.1.3.1.","2.0.2.4.","0.1.2..."};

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

    /** 1.0 = 原速；吃得越多越快，音调也跟着变高。 */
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
        int total = eighth * 64;
        float[] mix = new float[total];
        for (int bar = 0; bar < 8; bar++) {
            int r = ROOT[bar];
            int[] tones = {r + 24, r + 24 + (MINOR[bar] ? 3 : 4), r + 31, r + 36, r + 26};
            String p = PAT[bar];
            for (int i = 0; i < 8; i++) {
                char ch = p.charAt(i);
                if (ch < '0' || ch > '4') continue;
                addNote(mix, (bar * 8 + i) * eighth, (int) (eighth * 0.9), freq(tones[ch - '0']), 0.09f, false);
            }
            for (int i = 0; i < 4; i++) {
                addNote(mix, (bar * 8 + i * 2) * eighth, (int) (eighth * 1.8), freq(r + (i % 2 == 0 ? 0 : 7)), 0.12f, true);
            }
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
