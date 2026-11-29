package com.jack.tvbugs;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。两个人同时拍时，常用的几种各备两份轮流用。 */
final class Sfx {
    static final int SWAT = 0, BONK = 1, CLANG = 2, FRIEND = 3, NIBBLE = 4, GOLD = 5, COMBO = 6,
            TICK = 7, START = 8, OVER = 9, CLICK = 10, JOIN = 11, MOVE = 12;
    private static final int RATE = 22050;
    private final AudioTrack[][] voices = new AudioTrack[13][];
    private final int[] next = new int[13];

    Sfx() {
        voices[SWAT] = many(2, tone(320, 160, 70, 0.22f, 0.85f));                                   // 软软的“噗”
        voices[BONK] = many(2, concat(tone(300, 300, 25, 0.25f, 0.4f), tone(420, 900, 160, 0.24f, 0))); // “啵~嘤”往上弹
        voices[CLANG] = many(1, concat(tone(1500, 1400, 40, 0.22f, 0.1f), tone(900, 860, 180, 0.18f, 0)));
        voices[FRIEND] = many(1, concat(tone(880, 880, 120, 0.22f, 0), tone(660, 660, 220, 0.22f, 0)));
        voices[NIBBLE] = many(2, concat(tone(1200, 900, 30, 0.1f, 0.9f), silence(40), tone(1100, 800, 30, 0.1f, 0.9f)));
        voices[GOLD] = many(1, concat(tone(1175, 1175, 60, 0.24f, 0), tone(1480, 1480, 60, 0.24f, 0), tone(1760, 1760, 60, 0.24f, 0), tone(2349, 2349, 160, 0.24f, 0)));
        voices[COMBO] = many(1, concat(tone(784, 784, 60, 0.24f, 0), tone(988, 988, 60, 0.24f, 0), tone(1319, 1319, 130, 0.24f, 0)));
        voices[TICK] = many(1, tone(1600, 1600, 25, 0.2f, 0));
        voices[START] = many(1, concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 180, 0.26f, 0)));
        voices[OVER] = many(1, concat(tone(784, 784, 120, 0.26f, 0), tone(988, 988, 120, 0.26f, 0), tone(1175, 1175, 120, 0.26f, 0), tone(1568, 1568, 380, 0.26f, 0)));
        voices[CLICK] = many(1, tone(1400, 1400, 22, 0.18f, 0));
        voices[JOIN] = many(1, concat(tone(660, 660, 70, 0.24f, 0), tone(990, 990, 140, 0.24f, 0)));
        voices[MOVE] = many(1, tone(700, 760, 20, 0.08f, 0));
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

    static short[] silence(int ms) { return new short[RATE * ms / 1000]; }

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
