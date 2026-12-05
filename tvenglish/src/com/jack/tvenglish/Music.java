package com.jack.tvenglish;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 用代码合成的原创背景音乐：安静的学习氛围，旋律 + 低音两个声部，C - Am - Dm - G - Em - Am - F - G 走向，
 * 8 小节循环，节奏舒缓（BPM 96）。整段合成进 AudioTrack 静态缓冲区后无限循环。
 */
final class Music {
    private static final int RATE = 22050;
    private static final double BPM = 96;

    private static final int C4 = 60, D4 = 62, E4 = 64, F4 = 65, G4 = 67, A4 = 69, B4 = 71, C5 = 72, D5 = 74, E5 = 76;
    private static final int C3 = 48, D3 = 50, E3 = 52, F3 = 53, G2 = 43, A2 = 45, B2 = 47, G3 = 55, A3 = 57;

    // 每小节 4 拍，每拍 2 个八分音符，共 8 小节 = 64 个八分音符
    private static final int[] MELODY = {
            E4, G4, C5, G4, E5, 0, D5, C5,      // C
            C5, 0, A4, C5, E5, D5, C5, 0,       // Am
            D5, F4, A4, D5, F4, 0, E5, D5,      // Dm
            B4, 0, D5, G4, B4, 0, 0, 0,         // G
            G4, B4, E5, B4, G4, 0, A4, B4,      // Em
            C5, E5, A4, 0, C5, D5, E5, 0,       // Am
            A4, C5, F4, A4, C5, 0, D5, C5,      // F
            B4, D5, G4, B4, D5, 0, C5, 0,       // G → C
    };

    private static final int[] BASS = {
            C3, G3, E3, G3,  A2, E3, A3, E3,  D3, A3, F3, A3,  G2, D3, B2, D3,
            E3, B2, G3, B2,  A2, E3, A3, E3,  F3, C3, A3, C3,  G2, D3, G2, B2,
    };

    private static final float DUCK_LEVEL = 0.25f;
    private static final long DUCK_MS = 200;
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static Music live;
    private static float volume = 1f, volFrom = 1f, volTo = 1f;
    private static long volStart;
    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            float t = Math.min(1f, (SystemClock.uptimeMillis() - volStart) / (float) DUCK_MS);
            float e = t * t * (3 - 2 * t);   // smoothstep 缓动
            volume = volFrom + (volTo - volFrom) * e;
            if (live != null) live.applyVolume();
            if (t < 1f) UI.postDelayed(this, 16);
        }
    };

    /** 读音期间压低音乐（音量 x0.25），0.2 秒缓动过渡。主线程调用。 */
    static void duck(boolean on) {
        volFrom = volume; volTo = on ? DUCK_LEVEL : 1f; volStart = SystemClock.uptimeMillis();
        UI.removeCallbacks(TICK);
        TICK.run();
        android.util.Log.d("Speech", "music volume -> " + volTo);
    }

    private void applyVolume() {
        if (track == null) return;
        try { track.setVolume(volume); } catch (IllegalStateException ignored) { }
    }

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
            live = this;
            applyVolume();
        } catch (Exception e) {
            track = null;   // 拿不到音频资源时不放音乐
        }
    }

    /** 从头开始放。 */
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

    void release() {
        if (live == this) live = null;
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

        // 旋律：音色像music box，基音加一点高八度泛音，音头清楚、尾音自然衰减
        for (int i = 0; i < MELODY.length; i++) {
            if (MELODY[i] == 0) continue;
            addNote(mix, i * eighth, (int) (eighth * 1.7), freq(MELODY[i] + 12), 0.075f, false);
        }
        // 低音：三角波，每拍一个音
        for (int i = 0; i < BASS.length; i++) {
            addNote(mix, i * eighth * 2, (int) (eighth * 1.8), freq(BASS[i]), 0.11f, true);
        }

        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            float v = Math.max(-1f, Math.min(1f, mix[i]));
            out[i] = (short) (v * Short.MAX_VALUE);
        }
        return out;
    }

    private static void addNote(float[] mix, int start, int len, double f, float vol, boolean triangle) {
        int attack = RATE * 4 / 1000, release = Math.max(1, len / 5);
        double phase = 0, step = 2 * Math.PI * f / RATE;
        for (int k = 0; k < len && start + k < mix.length; k++) {
            phase += step;
            double s;
            if (triangle) {
                s = (2 / Math.PI) * Math.asin(Math.sin(phase));
            } else {
                s = Math.sin(phase) + 0.25 * Math.sin(2 * phase) + 0.08 * Math.sin(4 * phase);
                s *= 0.8;
            }
            double env;
            if (k < attack) env = k / (double) attack;
            else if (k > len - release) env = (len - k) / (double) release;
            else env = Math.exp(-2.2 * (k - attack) / (double) len);
            mix[start + k] += (float) (s * env * vol);
        }
    }
}
