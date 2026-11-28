package com.jack.tvfirework;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的两段原创音乐（八音盒一样的叮咚声 + 柔和低音）：
 * - 自由放烟花：Eb - Gm - Cm - Bb - Ab - Eb - Fm - Bb，76 BPM，安静的 8 小节循环。
 * - 烟花表演：Db - Ab - Bbm - Fm - Gb - Db - Gb - Ab 走两遍（第二遍更高更亮），92 BPM，16 小节只放一遍，
 *   再加一层很轻的和弦铺底。表演里的烟花按这段曲子的拍子绽开（showTime() 返回播放到第几秒）。
 */
final class Music {
    static final int RATE = 16000;
    static final double LOOP_BPM = 76, SHOW_BPM = 92;
    /** 表演曲子一共 16 小节 = 64 拍。 */
    static final float SHOW_LEN = (float) (64 * 60 / SHOW_BPM);

    // 音名 → MIDI
    private static final int
            DB2 = 37, EB2 = 39, F2 = 41, GB2 = 42, G2 = 43, AB2 = 44, BB2 = 46,
            C3 = 48, DB3 = 49, D3 = 50, EB3 = 51, F3 = 53,
            DB4 = 61, EB4 = 63, F4 = 65, GB4 = 66, G4 = 67, AB4 = 68, BB4 = 70,
            C5 = 72, DB5 = 73, D5 = 74, EB5 = 75, F5 = 77, GB5 = 78, G5 = 79, AB5 = 80, BB5 = 82,
            C6 = 84, DB6 = 85, EB6 = 87;

    // ---- 自由放：每小节 8 个八分音符，0 = 休止（前一个音继续余响）
    private static final int[] LOOP_MEL = {
            G4, BB4, EB5, 0, D5, EB5, BB4, 0,        // Eb
            D5, 0, BB4, G4, BB4, D5, G5, 0,          // Gm
            EB5, 0, G4, C5, EB5, D5, C5, 0,          // Cm
            D5, 0, F4, BB4, D5, 0, F5, 0,            // Bb
            EB5, C5, AB4, C5, EB5, 0, AB5, G5,       // Ab
            G5, 0, EB5, BB4, G4, BB4, EB5, 0,        // Eb
            F5, AB5, F5, C5, AB4, C5, F5, EB5,       // Fm
            D5, 0, BB4, 0, F4, 0, 0, 0,              // Bb
    };
    /** 每半小节一个低音。 */
    private static final int[] LOOP_BASS = {
            EB2, BB2, G2, D3, C3, G2, BB2, F2, AB2, EB3, EB2, BB2, F2, C3, BB2, F2,
    };

    // ---- 表演：16 小节
    private static final int[] SHOW_MEL = {
            F4, AB4, DB5, 0, F5, 0, EB5, DB5,        // Db
            C5, 0, EB5, 0, AB4, 0, C5, EB5,          // Ab
            DB5, 0, F5, DB5, BB4, 0, DB5, F5,        // Bbm
            C5, 0, AB4, 0, F4, AB4, C5, 0,           // Fm
            BB4, DB5, GB5, 0, F5, GB5, DB5, BB4,     // Gb
            AB4, 0, F5, 0, DB5, 0, AB4, 0,           // Db
            GB4, BB4, DB5, GB5, BB5, 0, AB5, GB5,    // Gb
            F5, 0, EB5, 0, C5, 0, EB5, 0,            // Ab
            AB5, 0, F5, AB5, DB6, 0, C6, AB5,        // Db（第二遍，高八度更亮）
            EB5, AB5, C6, 0, BB5, AB5, EB5, 0,       // Ab
            F5, 0, DB5, F5, BB5, 0, AB5, F5,         // Bbm
            AB5, 0, F5, C5, AB4, C5, F5, 0,          // Fm
            GB5, BB5, DB6, 0, BB5, GB5, DB5, GB5,    // Gb
            F5, AB5, DB6, 0, AB5, F5, DB5, F5,       // Db
            GB5, BB5, DB6, BB5, AB5, C6, EB6, C6,    // Gb → Ab
            DB6, 0, 0, 0, 0, 0, 0, 0,                // Db 收尾
    };
    private static final int[] SHOW_BASS = {
            DB3, AB2, AB2, EB3, BB2, F3, F2, C3, GB2, DB3, DB3, AB2, GB2, DB3, AB2, EB3,
            DB3, AB2, AB2, EB3, BB2, F3, F2, C3, GB2, DB3, DB3, AB2, GB2, DB3, AB2, DB2,
    };
    /** 铺底和弦（每小节一个，三个音）。 */
    private static final int[][] SHOW_PAD = {
            {DB4, F4, AB4}, {C5 - 12, EB4, AB4}, {DB4, F4, BB4}, {C5 - 12, F4, AB4},
            {DB4, GB4, BB4}, {DB4, F4, AB4}, {DB4, GB4, BB4}, {C5 - 12, EB4, AB4},
    };

    private AudioTrack loop, show;
    private int loopFrames, showFrames;

    Music() {
        short[] a = renderLoop();
        loopFrames = a.length;
        loop = build(a);
        if (loop != null) {
            try { loop.setLoopPoints(0, loopFrames, -1); } catch (Exception e) { loop.release(); loop = null; }
        }
        short[] b = renderShow();
        showFrames = b.length;
        show = build(b);
    }

    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t = new AudioTrack(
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
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (Exception e) {
            return null;   // 拿不到音频资源时不放音乐
        }
    }

    /** 自由放烟花的循环曲：从头放。 */
    void playLoop() {
        pauseShow();
        if (loop == null) return;
        try {
            if (loop.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) loop.pause();
            loop.stop();
            loop.reloadStaticData();
            loop.setLoopPoints(0, loopFrames, -1);
            loop.play();
        } catch (IllegalStateException ignored) {
        }
    }

    void resumeLoop() {
        pauseShow();
        if (loop == null) return;
        try { loop.play(); } catch (IllegalStateException ignored) { }
    }

    /** 表演曲子：从第 sec 秒开始放（暂停回来、中途打开音乐时用来对齐）。 */
    void playShowFrom(float sec) {
        pauseLoop();
        if (show == null) return;
        int frame = (int) (sec * RATE);
        if (frame < 0) frame = 0;
        if (frame >= showFrames - 1) { pauseShow(); return; }
        try {
            if (show.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) show.pause();
            if (frame == 0) { show.stop(); show.reloadStaticData(); }
            else show.setPlaybackHeadPosition(frame);
            show.play();
        } catch (Exception ignored) {
        }
    }

    /** 表演曲子放到第几秒；没在放（或没有声音资源）返回 -1。 */
    float showTime() {
        if (show == null) return -1;
        try {
            if (show.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) return -1;
            return show.getPlaybackHeadPosition() / (float) RATE;
        } catch (Exception e) {
            return -1;
        }
    }

    void pause() { pauseLoop(); pauseShow(); }

    private void pauseLoop() {
        if (loop == null) return;
        try { if (loop.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) loop.pause(); } catch (IllegalStateException ignored) { }
    }

    private void pauseShow() {
        if (show == null) return;
        try { if (show.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) show.pause(); } catch (IllegalStateException ignored) { }
    }

    void release() {
        if (loop != null) { loop.release(); loop = null; }
        if (show != null) { show.release(); show = null; }
    }

    // ------------------------------------------------------------------ 合成

    private static double freq(int midi) { return 440.0 * Math.pow(2, (midi - 69) / 12.0); }

    private static short[] renderLoop() {
        int eighth = (int) (RATE * 60.0 / LOOP_BPM / 2);
        int total = eighth * LOOP_MEL.length;
        float[] mix = new float[total];
        for (int i = 0; i < LOOP_MEL.length; i++)
            if (LOOP_MEL[i] != 0) bell(mix, i * eighth, eighth * 4, freq(LOOP_MEL[i]), 0.17f, true);
        for (int i = 0; i < LOOP_BASS.length; i++)
            soft(mix, i * eighth * 4, (int) (eighth * 3.9), freq(LOOP_BASS[i]), 0.13f, true);
        return toPcm(mix);
    }

    private static short[] renderShow() {
        int eighth = (int) (RATE * 60.0 / SHOW_BPM / 2);
        int total = eighth * SHOW_MEL.length + RATE * 3 / 2;   // 最后一个音多留 1.5 秒余响
        float[] mix = new float[total];
        for (int i = 0; i < SHOW_MEL.length; i++)
            if (SHOW_MEL[i] != 0) bell(mix, i * eighth, i == SHOW_MEL.length - 8 ? eighth * 12 : eighth * 4, freq(SHOW_MEL[i]), 0.16f, false);
        for (int i = 0; i < SHOW_BASS.length; i++)
            soft(mix, i * eighth * 4, (int) (eighth * (i == SHOW_BASS.length - 1 ? 8 : 3.9)), freq(SHOW_BASS[i]), 0.13f, true);
        for (int bar = 0; bar < 16; bar++) {
            int[] ch = SHOW_PAD[bar % 8];
            float v = bar < 8 ? 0.022f : 0.032f;   // 第二遍铺底更厚一点
            for (int n : ch) soft(mix, bar * eighth * 8, bar == 15 ? eighth * 12 : eighth * 8, freq(n), v, false);
        }
        return toPcm(mix);
    }

    private static short[] toPcm(float[] mix) {
        short[] out = new short[mix.length];
        for (int i = 0; i < mix.length; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    /** 八音盒式的叮：快速起音、指数衰减的余响。 */
    private static void bell(float[] mix, int start, int len, double f, float vol, boolean soft) {
        int attack = RATE * 4 / 1000;
        double step = 2 * Math.PI * f / RATE, phase = 0;
        double decay = soft ? 3.4 : 2.8;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s = Math.sin(phase) + 0.32 * Math.sin(2 * phase) + 0.08 * Math.sin(3 * phase);
            double env = (k < attack ? k / (double) attack : 1.0) * Math.exp(-decay * k / RATE);
            if (k > len - 400) env *= (len - k) / 400.0;   // 结尾收干净，不出咔哒声
            mix[start + k] += (float) (s * env * vol * 0.7);
        }
    }

    /** 柔和的长音：三角波（低音）或正弦（铺底），慢起慢收。 */
    private static void soft(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 30 / 1000, release = Math.max(1, len / 3);
        double step = 2 * Math.PI * f / RATE, phase = 0;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s = triangle ? (2 / Math.PI) * Math.asin(Math.sin(phase)) : Math.sin(phase);
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = 1.0 - 0.25 * (k - attack) / (double) len;
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
