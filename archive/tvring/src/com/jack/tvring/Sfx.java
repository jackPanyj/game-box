package com.jack.tvring;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int THROW = 0, CLINK = 1, WIN = 2, BOUNCE = 3, THUD = 4, LOCK = 5, START = 6, OVER = 7, CLICK = 8, NEW = 9, SPIN = 10, MOVE = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[THROW] = build(tone(500, 900, 140, 0.1f, 0.75f));
        tracks[CLINK] = build(concat(tone(2093, 2000, 40, 0.24f, 0.05f), tone(2637, 2500, 120, 0.16f, 0)));
        tracks[WIN] = build(concat(tone(880, 880, 70, 0.26f, 0), tone(1109, 1109, 70, 0.26f, 0), tone(1319, 1319, 70, 0.26f, 0), tone(1760, 1760, 200, 0.26f, 0)));
        tracks[BOUNCE] = build(concat(tone(1760, 1600, 40, 0.2f, 0.05f), tone(600, 400, 90, 0.16f, 0.3f)));
        tracks[THUD] = build(tone(160, 90, 90, 0.3f, 0.6f));
        tracks[LOCK] = build(concat(tone(988, 988, 40, 0.2f, 0), tone(1319, 1319, 60, 0.2f, 0)));
        tracks[START] = build(concat(tone(440, 440, 90, 0.28f, 0), tone(554, 554, 90, 0.28f, 0), tone(659, 659, 90, 0.28f, 0), tone(880, 880, 200, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 120, 0.28f, 0), tone(740, 740, 120, 0.28f, 0), tone(831, 831, 120, 0.28f, 0), tone(880, 880, 380, 0.28f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[NEW] = build(concat(tone(1319, 1319, 80, 0.24f, 0), tone(1047, 1047, 80, 0.24f, 0), tone(1319, 1319, 80, 0.24f, 0),
                tone(1760, 1760, 80, 0.24f, 0), tone(2093, 2093, 260, 0.22f, 0)));
        tracks[SPIN] = build(concat(tone(1500, 1700, 50, 0.14f, 0), tone(1700, 1500, 50, 0.14f, 0), tone(1500, 1800, 50, 0.14f, 0), tone(1800, 2000, 80, 0.14f, 0)));
        tracks[MOVE] = build(tone(760, 820, 24, 0.1f, 0));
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
