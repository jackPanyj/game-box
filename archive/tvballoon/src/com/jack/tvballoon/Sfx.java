package com.jack.tvballoon;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int THROW = 0, POP = 1, GOLD = 2, FREEZE = 3, RAINBOW = 4, MISS = 5, TICK = 6, START = 7, OVER = 8, CLICK = 9, WRONG = 10, COMBO = 11, TARGET = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[THROW] = build(tone(900, 500, 70, 0.1f, 0.7f));
        tracks[POP] = build(concat(tone(260, 120, 45, 0.45f, 0.85f), tone(700, 900, 40, 0.12f, 0)));
        tracks[GOLD] = build(concat(tone(1175, 1175, 60, 0.26f, 0), tone(1480, 1480, 60, 0.26f, 0), tone(1760, 1760, 60, 0.26f, 0), tone(2349, 2349, 150, 0.24f, 0)));
        tracks[FREEZE] = build(concat(tone(2093, 1760, 90, 0.18f, 0), tone(1760, 1397, 90, 0.18f, 0), tone(1397, 1047, 200, 0.18f, 0.05f)));
        tracks[RAINBOW] = build(concat(tone(523, 523, 50, 0.24f, 0), tone(659, 659, 50, 0.24f, 0), tone(784, 784, 50, 0.24f, 0),
                tone(1047, 1047, 50, 0.24f, 0), tone(1319, 1319, 50, 0.24f, 0), tone(1568, 1568, 160, 0.24f, 0)));
        tracks[MISS] = build(tone(180, 120, 60, 0.22f, 0.5f));
        tracks[TICK] = build(tone(1600, 1600, 25, 0.2f, 0));
        tracks[START] = build(concat(tone(659, 659, 80, 0.28f, 0), tone(831, 831, 80, 0.28f, 0), tone(988, 988, 80, 0.28f, 0), tone(1319, 1319, 180, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(988, 988, 120, 0.28f, 0), tone(831, 831, 120, 0.28f, 0), tone(988, 988, 120, 0.28f, 0), tone(1319, 1319, 380, 0.28f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[WRONG] = build(concat(tone(440, 440, 80, 0.18f, 0), tone(370, 370, 140, 0.16f, 0)));
        tracks[COMBO] = build(concat(tone(988, 988, 60, 0.24f, 0), tone(1319, 1319, 60, 0.24f, 0), tone(1661, 1661, 120, 0.24f, 0)));
        tracks[TARGET] = build(concat(tone(784, 784, 90, 0.24f, 0), tone(784, 784, 90, 0.0f, 0), tone(1047, 1047, 160, 0.24f, 0)));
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
