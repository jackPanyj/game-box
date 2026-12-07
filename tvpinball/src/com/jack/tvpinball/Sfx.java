package com.jack.tvpinball;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int FLIP = 0, BUMPER = 1, SLING = 2, TARGET = 3, LANE = 4, RAMP = 5, LAUNCH = 6, DRAIN = 7, SAVE = 8, MULTI = 9, NUDGE = 10, TILT = 11, START = 12, OVER = 13, CLICK = 14, BONUS = 15, CHARGE = 16;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[17];

    Sfx() {
        tracks[FLIP] = build(tone(190, 120, 45, 0.22f, 0.6f));
        tracks[BUMPER] = build(concat(tone(820, 1320, 45, 0.26f, 0), tone(1320, 1180, 90, 0.18f, 0)));
        tracks[SLING] = build(tone(620, 300, 70, 0.22f, 0.3f));
        tracks[TARGET] = build(concat(tone(420, 400, 30, 0.22f, 0.5f), tone(760, 980, 90, 0.2f, 0)));
        tracks[LANE] = build(concat(tone(1175, 1175, 50, 0.18f, 0), tone(1568, 1568, 80, 0.18f, 0)));
        tracks[RAMP] = build(concat(tone(440, 880, 160, 0.2f, 0), tone(880, 1760, 160, 0.18f, 0)));
        tracks[LAUNCH] = build(tone(140, 620, 220, 0.26f, 0.5f));
        tracks[DRAIN] = build(concat(tone(523, 392, 160, 0.24f, 0), tone(392, 262, 300, 0.24f, 0)));
        tracks[SAVE] = build(concat(tone(659, 659, 70, 0.24f, 0), tone(880, 880, 70, 0.24f, 0), tone(1319, 1319, 160, 0.24f, 0)));
        tracks[MULTI] = build(concat(tone(523, 523, 70, 0.24f, 0), tone(659, 659, 70, 0.24f, 0), tone(784, 784, 70, 0.24f, 0), tone(1047, 1047, 70, 0.24f, 0), tone(1319, 1319, 70, 0.24f, 0), tone(1568, 1568, 220, 0.24f, 0)));
        tracks[NUDGE] = build(tone(120, 80, 100, 0.28f, 0.7f));
        tracks[TILT] = build(concat(tone(330, 310, 160, 0.22f, 0.1f), tone(262, 250, 260, 0.22f, 0.1f)));
        tracks[START] = build(concat(tone(392, 392, 80, 0.26f, 0), tone(523, 523, 80, 0.26f, 0), tone(659, 659, 80, 0.26f, 0), tone(784, 784, 200, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 120, 0.26f, 0), tone(784, 784, 120, 0.26f, 0), tone(1047, 1047, 120, 0.26f, 0), tone(1319, 1319, 360, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[BONUS] = build(concat(tone(988, 988, 60, 0.24f, 0), tone(1319, 1319, 60, 0.24f, 0), tone(1976, 1976, 160, 0.22f, 0)));
        tracks[CHARGE] = build(tone(300, 900, 900, 0.1f, 0));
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
