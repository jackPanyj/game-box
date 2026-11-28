package com.jack.tvfirework;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。升空、绽开这类会叠在一起的声音各备几份轮流用。 */
final class Sfx {
    static final int LAUNCH = 0, BOOM = 1, BOOM_HI = 2, CRACKLE = 3, SELECT = 4, CLICK = 5, START = 6, BRAVO = 7;
    private static final int RATE = 22050;
    private final AudioTrack[][] voices = new AudioTrack[8][];
    private final int[] next = new int[8];

    Sfx() {
        voices[LAUNCH] = many(3, whoosh());
        voices[BOOM] = many(3, boom(70, 0.55f, 0.32f));
        voices[BOOM_HI] = many(2, boom(120, 0.4f, 0.26f));
        voices[CRACKLE] = many(2, crackle());
        voices[SELECT] = many(1, tone(880, 1040, 45, 0.12f, 0));
        voices[CLICK] = many(1, tone(1400, 1400, 22, 0.18f, 0));
        voices[START] = many(1, concat(tone(622, 622, 90, 0.24f, 0), tone(784, 784, 90, 0.24f, 0), tone(932, 932, 90, 0.24f, 0), tone(1245, 1245, 220, 0.24f, 0)));
        voices[BRAVO] = many(1, concat(tone(1109, 1109, 110, 0.22f, 0), tone(1397, 1397, 110, 0.22f, 0), tone(1661, 1661, 110, 0.22f, 0), tone(2217, 2217, 420, 0.22f, 0)));
    }

    void play(int id) {
        if (id < 0 || id >= voices.length || voices[id] == null) return;
        AudioTrack[] v = voices[id];
        AudioTrack t = v[next[id]];
        next[id] = (next[id] + 1) % v.length;
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
        }
    }

    void release() {
        for (AudioTrack[] v : voices) if (v != null) for (AudioTrack t : v) if (t != null) t.release();
    }

    private static AudioTrack[] many(int n, short[] pcm) {
        AudioTrack[] a = new AudioTrack[n];
        for (int i = 0; i < n; i++) a[i] = build(pcm);
        return a;
    }

    /** 升空：柔和的“咻——”，音调慢慢升高。 */
    private static short[] whoosh() {
        int n = RATE * 420 / 1000;
        short[] out = new short[n];
        double phase = 0, lp = 0;
        java.util.Random rnd = new java.util.Random(11);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (700 + 900 * t * t) / RATE;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.25;
            double s = Math.sin(phase) * 0.35 + lp * 0.9;
            double env = Math.min(1, t * 6) * (1 - t) * (1 - t);
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * 0.16)) * Short.MAX_VALUE);
        }
        return out;
    }

    /** 绽开：低沉柔软的“嘭”，不刺耳。 */
    private static short[] boom(double f, float sec, float vol) {
        int n = (int) (RATE * sec);
        short[] out = new short[n];
        double phase = 0, lp = 0, lp2 = 0;
        java.util.Random rnd = new java.util.Random((long) f);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            phase += 2 * Math.PI * f * (1 - 0.4 * Math.min(1, t / sec)) / RATE;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.12;
            lp2 += (lp - lp2) * 0.2;
            double s = Math.sin(phase) * 0.7 + lp2 * 3.0;
            double env = Math.min(1, i / (RATE * 0.004)) * Math.exp(-6.0 * t / sec);
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * vol)) * Short.MAX_VALUE);
        }
        return out;
    }

    /** 噼啪：一串细碎的小响声。 */
    private static short[] crackle() {
        int n = RATE * 450 / 1000;
        short[] out = new short[n];
        java.util.Random rnd = new java.util.Random(5);
        float[] mix = new float[n];
        for (int c = 0; c < 16; c++) {
            int at = rnd.nextInt(n - 400);
            float v = 0.1f + rnd.nextFloat() * 0.12f;
            for (int k = 0; k < 300; k++) mix[at + k] += (float) ((rnd.nextDouble() * 2 - 1) * v * Math.exp(-k / 50.0));
        }
        for (int i = 0; i < n; i++) out[i] = (short) (Math.max(-1, Math.min(1, mix[i])) * Short.MAX_VALUE);
        return out;
    }

    static short[] tone(double f0, double f1, int ms, float vol, float noise) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0, lp = 0;
        java.util.Random rnd = new java.util.Random(ms * 31L + (long) f0);
        int attack = Math.max(1, RATE * 3 / 1000);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (f0 + (f1 - f0) * t) / RATE;
            double s = Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.2;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.35;
            s = s * (1 - noise) + lp * 1.6 * noise;
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.0 * t);
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * vol)) * Short.MAX_VALUE);
        }
        return out;
    }

    static short[] concat(short[]... parts) {
        int len = 0;
        for (short[] p : parts) len += p.length;
        short[] out = new short[len];
        int pos = 0;
        for (short[] p : parts) { System.arraycopy(p, 0, out, pos, p.length); pos += p.length; }
        return out;
    }

    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (Exception e) {
            return null;
        }
    }
}
