package com.jack.tvfarm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：种子落土、浇水、发芽、收获、金币、咯咯哒、哞…… */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, OPEN = 2, PLANT = 3, WATER = 4, SPROUT = 5, HARVEST = 6, COIN = 7, BUY = 8, CLUCK = 9, MOO = 10, ORDER = 11, NO = 12, CLOSE = 13, UNLOCK = 14;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[15];

    Sfx() {
        tracks[CLICK] = build(tone(1250, 1250, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(760, 840, 20, 0.08f, 0));
        tracks[OPEN] = build(concat(tone(600, 800, 50, 0.18f, 0), tone(900, 1100, 60, 0.16f, 0)));
        tracks[PLANT] = build(concat(tone(240, 180, 60, 0.26f, 0.6f), tone(660, 880, 70, 0.16f, 0)));
        tracks[WATER] = build(tone(900, 500, 320, 0.16f, 0.8f));
        tracks[SPROUT] = build(tone(500, 1200, 120, 0.14f, 0));
        tracks[HARVEST] = build(concat(tone(400, 900, 80, 0.24f, 0), tone(1047, 1047, 60, 0.2f, 0), tone(1319, 1319, 120, 0.2f, 0)));
        tracks[COIN] = build(concat(tone(1568, 1568, 45, 0.18f, 0), tone(2093, 2093, 110, 0.16f, 0)));
        tracks[BUY] = build(concat(tone(784, 784, 60, 0.22f, 0), tone(988, 988, 60, 0.22f, 0), tone(1175, 1175, 60, 0.22f, 0), tone(1568, 1568, 200, 0.2f, 0)));
        tracks[CLUCK] = build(concat(tone(900, 700, 50, 0.16f, 0.3f), tone(1000, 800, 50, 0.16f, 0.3f), tone(1200, 900, 90, 0.16f, 0.3f)));
        tracks[MOO] = build(tone(180, 140, 420, 0.24f, 0.15f));
        tracks[ORDER] = build(concat(tone(659, 659, 80, 0.24f, 0), tone(784, 784, 80, 0.24f, 0), tone(1047, 1047, 80, 0.24f, 0), tone(1319, 1319, 80, 0.22f, 0), tone(1568, 1568, 260, 0.2f, 0)));
        tracks[NO] = build(concat(tone(400, 360, 90, 0.16f, 0), tone(400, 360, 90, 0.16f, 0)));
        tracks[CLOSE] = build(concat(tone(1000, 800, 50, 0.16f, 0), tone(800, 600, 60, 0.14f, 0)));
        tracks[UNLOCK] = build(concat(tone(523, 523, 70, 0.22f, 0), tone(784, 784, 70, 0.22f, 0), tone(1047, 1047, 240, 0.22f, 0)));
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
