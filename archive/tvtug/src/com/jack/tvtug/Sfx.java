package com.jack.tvtug;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int TAP = 0, GOOD = 1, PERFECT = 2, CLICK = 3, START = 4, WIN = 5, LOSE = 6, COUNT = 7, GO = 8, ROUND = 9, CHEER = 10, MOVE = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[TAP] = build(tone(220, 160, 45, 0.22f, 0.45f));
        tracks[GOOD] = build(concat(tone(880, 880, 40, 0.2f, 0), tone(1175, 1175, 70, 0.2f, 0)));
        tracks[PERFECT] = build(concat(tone(1047, 1047, 40, 0.24f, 0), tone(1397, 1397, 40, 0.24f, 0), tone(1760, 1760, 100, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[START] = build(concat(tone(659, 659, 80, 0.26f, 0), tone(784, 784, 80, 0.26f, 0), tone(988, 988, 160, 0.26f, 0)));
        tracks[WIN] = build(concat(tone(659, 659, 110, 0.28f, 0), tone(831, 831, 110, 0.28f, 0), tone(988, 988, 110, 0.28f, 0), tone(1319, 1319, 420, 0.28f, 0)));
        tracks[LOSE] = build(concat(tone(659, 659, 140, 0.22f, 0), tone(587, 587, 140, 0.22f, 0), tone(659, 659, 260, 0.22f, 0)));
        tracks[COUNT] = build(tone(880, 880, 90, 0.22f, 0));
        tracks[GO] = build(concat(tone(1319, 1319, 60, 0.26f, 0), tone(1760, 1760, 220, 0.26f, 0)));
        tracks[ROUND] = build(concat(tone(988, 988, 80, 0.24f, 0), tone(1319, 1319, 80, 0.24f, 0), tone(1568, 1568, 220, 0.24f, 0)));
        tracks[CHEER] = build(concat(tone(500, 900, 120, 0.12f, 0.8f), tone(900, 700, 260, 0.1f, 0.85f)));
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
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
