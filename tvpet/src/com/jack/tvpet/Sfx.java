package com.jack.tvpet;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：啊呜、咯咯笑、泡泡、晚安小曲…… */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, OPEN = 2, CHOMP = 3, YUM = 4, GIGGLE = 5, HOP = 6, STAR = 7, CATCH = 8, MISS = 9, BUBBLE = 10, SPLASH = 11, SLEEP = 12, WAKE = 13, CRACK = 14, HATCH = 15, GROW = 16, UNLOCK = 17, NO = 18, THROW = 19, BOO = 20;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[21];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(820, 900, 22, 0.08f, 0));
        tracks[OPEN] = build(concat(tone(660, 880, 50, 0.18f, 0), tone(990, 1180, 60, 0.16f, 0)));
        tracks[CHOMP] = build(concat(tone(220, 160, 45, 0.3f, 0.55f), tone(180, 140, 40, 0.18f, 0.6f)));
        tracks[YUM] = build(concat(tone(700, 900, 90, 0.2f, 0), tone(900, 1300, 140, 0.2f, 0)));
        tracks[GIGGLE] = build(concat(tone(1100, 1300, 50, 0.16f, 0), tone(1000, 1250, 50, 0.16f, 0), tone(1150, 1400, 70, 0.16f, 0)));
        tracks[HOP] = build(tone(380, 760, 110, 0.18f, 0));
        tracks[STAR] = build(concat(tone(1319, 1319, 50, 0.2f, 0), tone(1760, 1760, 50, 0.2f, 0), tone(2349, 2349, 120, 0.18f, 0)));
        tracks[CATCH] = build(concat(tone(523, 523, 60, 0.26f, 0), tone(784, 784, 60, 0.26f, 0), tone(1047, 1047, 140, 0.24f, 0)));
        tracks[MISS] = build(tone(500, 330, 180, 0.16f, 0));
        tracks[BUBBLE] = build(tone(900, 1500, 45, 0.12f, 0));
        tracks[SPLASH] = build(tone(600, 300, 260, 0.2f, 0.85f));
        tracks[SLEEP] = build(concat(tone(784, 784, 160, 0.16f, 0), tone(659, 659, 160, 0.16f, 0), tone(523, 523, 320, 0.15f, 0)));
        tracks[WAKE] = build(concat(tone(523, 523, 90, 0.2f, 0), tone(659, 659, 90, 0.2f, 0), tone(784, 784, 90, 0.2f, 0), tone(1047, 1047, 200, 0.2f, 0)));
        tracks[CRACK] = build(tone(1400, 900, 40, 0.24f, 0.7f));
        tracks[HATCH] = build(concat(tone(300, 600, 120, 0.22f, 0.5f), tone(784, 784, 70, 0.24f, 0), tone(988, 988, 70, 0.24f, 0), tone(1319, 1319, 220, 0.24f, 0)));
        tracks[GROW] = build(concat(tone(392, 392, 80, 0.22f, 0), tone(523, 523, 80, 0.22f, 0), tone(659, 659, 80, 0.22f, 0), tone(784, 784, 80, 0.22f, 0), tone(1047, 1047, 260, 0.22f, 0)));
        tracks[UNLOCK] = build(concat(tone(1047, 1047, 70, 0.22f, 0), tone(1319, 1319, 70, 0.22f, 0), tone(1568, 1568, 70, 0.22f, 0), tone(2093, 2093, 240, 0.2f, 0)));
        tracks[NO] = build(concat(tone(420, 380, 90, 0.18f, 0), tone(420, 380, 90, 0.18f, 0)));
        tracks[THROW] = build(tone(500, 1100, 140, 0.12f, 0.3f));
        tracks[BOO] = build(concat(tone(300, 900, 120, 0.24f, 0), tone(1200, 1200, 120, 0.2f, 0)));
    }

    void play(int id) {
        AudioTrack t = id >= 0 && id < tracks.length ? tracks[id] : null;
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
        }
    }

    void release() { for (AudioTrack t : tracks) if (t != null) t.release(); }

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
