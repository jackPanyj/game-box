package com.jack.tvroom;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, DROP = 2, SWITCH = 3, MEOW = 4, WOOF = 5, BOUNCE = 6, SPARKLE = 7, SWEEP = 8, ERASE = 9, FLIP = 10, PAINT = 11, START = 12, CHIRP = 13, DING = 14, WHOOSH = 15;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[16];

    Sfx() {
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
        tracks[DROP] = build(concat(tone(500, 220, 70, 0.26f, 0.3f), tone(330, 330, 40, 0.12f, 0)));
        tracks[SWITCH] = build(concat(tone(1800, 1600, 15, 0.22f, 0.5f), tone(1200, 1200, 30, 0.12f, 0)));
        tracks[MEOW] = build(concat(tone(700, 1000, 120, 0.2f, 0), tone(1000, 600, 220, 0.2f, 0)));
        tracks[WOOF] = build(concat(tone(260, 180, 90, 0.3f, 0.35f), tone(0.01, 0.01, 60, 0f, 0), tone(280, 190, 90, 0.3f, 0.35f)));
        tracks[BOUNCE] = build(concat(tone(220, 660, 90, 0.24f, 0), tone(660, 440, 120, 0.18f, 0)));
        tracks[SPARKLE] = build(concat(tone(1568, 1568, 50, 0.14f, 0), tone(2093, 2093, 50, 0.14f, 0), tone(2637, 2637, 120, 0.12f, 0)));
        tracks[SWEEP] = build(tone(300, 1200, 300, 0.12f, 0.6f));
        tracks[ERASE] = build(concat(tone(800, 300, 160, 0.2f, 0.4f)));
        tracks[FLIP] = build(concat(tone(500, 900, 60, 0.18f, 0), tone(900, 500, 60, 0.18f, 0)));
        tracks[PAINT] = build(concat(tone(660, 660, 50, 0.18f, 0), tone(990, 990, 90, 0.18f, 0)));
        tracks[START] = build(concat(tone(523, 523, 80, 0.26f, 0), tone(698, 698, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1047, 1047, 180, 0.26f, 0)));
        tracks[CHIRP] = build(concat(tone(2200, 2800, 50, 0.14f, 0), tone(2400, 3000, 50, 0.14f, 0), tone(2600, 3200, 70, 0.14f, 0)));
        tracks[DING] = build(concat(tone(1319, 1319, 120, 0.2f, 0), tone(1047, 1047, 260, 0.2f, 0)));
        tracks[WHOOSH] = build(tone(200, 900, 380, 0.2f, 0.7f));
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
