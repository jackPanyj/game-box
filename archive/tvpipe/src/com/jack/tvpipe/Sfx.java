package com.jack.tvpipe;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int MOVE = 0, TURN = 1, CLICK = 2, START = 3, WIN = 4, BUMP = 5, WATER = 6, BLOOM = 7, CONNECT = 8;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[9];

    Sfx() {
        tracks[MOVE] = build(tone(640, 700, 18, 0.07f, 0));
        tracks[TURN] = build(concat(tone(420, 620, 45, 0.16f, 0.25f), tone(880, 880, 30, 0.1f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(392, 392, 80, 0.24f, 0), tone(587, 587, 80, 0.24f, 0), tone(784, 784, 160, 0.24f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.26f, 0), tone(932, 932, 110, 0.26f, 0), tone(1175, 1175, 110, 0.26f, 0),
                tone(1568, 1568, 120, 0.26f, 0), tone(1397, 1397, 110, 0.24f, 0), tone(1568, 1568, 380, 0.26f, 0)));
        tracks[BUMP] = build(tone(240, 200, 60, 0.14f, 0.4f));
        tracks[WATER] = build(concat(tone(300, 700, 120, 0.14f, 0.5f), tone(500, 900, 140, 0.12f, 0.5f), tone(400, 800, 160, 0.1f, 0.5f)));
        tracks[BLOOM] = build(concat(tone(1047, 1047, 60, 0.22f, 0), tone(1319, 1319, 60, 0.22f, 0), tone(1568, 1568, 60, 0.22f, 0), tone(2093, 2093, 200, 0.2f, 0)));
        tracks[CONNECT] = build(tone(900, 1300, 60, 0.12f, 0.1f));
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
