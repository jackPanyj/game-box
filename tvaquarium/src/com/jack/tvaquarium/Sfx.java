package com.jack.tvaquarium;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, FEED = 2, NIBBLE = 3, COIN = 4, SHELL = 5, SPLASH = 6, PLACE = 7, BABY = 8, NOPE = 9, OPEN = 10, PEARL = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLICK] = build(tone(1200, 1200, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(620, 700, 24, 0.07f, 0));
        tracks[FEED] = build(concat(tone(2200, 1800, 30, 0.08f, 0.7f), tone(2000, 1600, 30, 0.07f, 0.7f), tone(1900, 1500, 40, 0.06f, 0.7f)));
        tracks[NIBBLE] = build(concat(tone(500, 800, 35, 0.16f, 0), tone(700, 1000, 35, 0.12f, 0)));
        tracks[COIN] = build(concat(tone(1319, 1319, 50, 0.18f, 0), tone(1976, 1976, 120, 0.18f, 0)));
        tracks[SHELL] = build(concat(tone(988, 988, 50, 0.16f, 0), tone(1480, 1480, 110, 0.15f, 0)));
        tracks[SPLASH] = build(concat(tone(400, 200, 90, 0.18f, 0.8f), tone(900, 1300, 70, 0.12f, 0.2f)));
        tracks[PLACE] = build(concat(tone(220, 160, 90, 0.26f, 0.3f), tone(660, 660, 60, 0.12f, 0)));
        tracks[BABY] = build(concat(tone(784, 784, 80, 0.18f, 0), tone(988, 988, 80, 0.18f, 0), tone(1175, 1175, 80, 0.18f, 0), tone(1568, 1568, 220, 0.18f, 0)));
        tracks[NOPE] = build(concat(tone(330, 300, 90, 0.16f, 0), tone(294, 260, 140, 0.14f, 0)));
        tracks[OPEN] = build(concat(tone(587, 587, 60, 0.16f, 0), tone(880, 880, 110, 0.16f, 0)));
        tracks[PEARL] = build(concat(tone(1568, 1568, 60, 0.16f, 0), tone(2093, 2093, 60, 0.16f, 0), tone(2637, 2637, 160, 0.14f, 0)));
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
