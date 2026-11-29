package com.jack.tvbowling;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int START = 0, CLICK = 1, MOVE = 2, ROLL = 3, PINS = 4, STRIKE = 5, SPARE = 6, GOOD = 7, AWW = 8, GUTTER = 9, BUMP = 10, SWEEP = 11, TURN = 12, OVER = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[START] = build(concat(tone(659, 659, 80, 0.26f, 0), tone(831, 831, 80, 0.26f, 0), tone(988, 988, 80, 0.26f, 0), tone(1319, 1319, 180, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(760, 820, 22, 0.10f, 0));
        tracks[ROLL] = build(concat(tone(140, 120, 120, 0.10f, 0.6f), tone(120, 100, 700, 0.16f, 0.55f)));
        tracks[PINS] = build(concat(tone(1100, 600, 50, 0.28f, 0.8f), tone(700, 380, 140, 0.20f, 0.65f)));
        tracks[STRIKE] = build(concat(tone(523, 523, 80, 0.26f, 0), tone(659, 659, 80, 0.26f, 0), tone(784, 784, 80, 0.26f, 0), tone(1047, 1047, 80, 0.26f, 0),
                tone(784, 784, 80, 0.26f, 0), tone(1047, 1047, 80, 0.26f, 0), tone(1319, 1319, 320, 0.26f, 0)));
        tracks[SPARE] = build(concat(tone(784, 784, 80, 0.26f, 0), tone(988, 988, 80, 0.26f, 0), tone(1319, 1319, 220, 0.26f, 0)));
        tracks[GOOD] = build(concat(tone(880, 880, 70, 0.22f, 0), tone(1175, 1175, 120, 0.22f, 0)));
        tracks[AWW] = build(concat(tone(440, 400, 140, 0.18f, 0), tone(370, 330, 220, 0.16f, 0)));
        tracks[GUTTER] = build(tone(260, 180, 260, 0.14f, 0.5f));
        tracks[BUMP] = build(concat(tone(420, 700, 60, 0.20f, 0), tone(700, 520, 80, 0.14f, 0)));
        tracks[SWEEP] = build(concat(tone(200, 260, 160, 0.10f, 0.6f), tone(260, 200, 200, 0.08f, 0.6f)));
        tracks[TURN] = build(concat(tone(660, 660, 70, 0.22f, 0), tone(880, 880, 120, 0.22f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 120, 0.26f, 0), tone(831, 831, 120, 0.26f, 0), tone(988, 988, 120, 0.26f, 0), tone(1319, 1319, 420, 0.26f, 0)));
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
