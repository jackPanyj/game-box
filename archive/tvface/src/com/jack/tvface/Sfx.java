package com.jack.tvface;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, BOING = 2, HONK = 3, SLIDE = 4, POP = 5, KAZOO = 6, BLIP = 7, SPIN = 8, SNAP = 9, START = 10, WOBBLE = 11, BLINK = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[MOVE] = build(tone(620, 700, 26, 0.1f, 0));
        tracks[BOING] = build(concat(tone(180, 520, 90, 0.28f, 0), tone(520, 300, 160, 0.22f, 0)));
        tracks[HONK] = build(concat(tone(330, 310, 110, 0.24f, 0.25f), tone(260, 250, 150, 0.24f, 0.25f)));
        tracks[SLIDE] = build(tone(400, 1500, 260, 0.2f, 0));
        tracks[POP] = build(concat(tone(900, 1600, 40, 0.24f, 0), tone(1600, 1200, 50, 0.12f, 0)));
        tracks[KAZOO] = build(concat(tone(440, 470, 90, 0.18f, 0.15f), tone(470, 392, 90, 0.18f, 0.15f), tone(523, 523, 140, 0.18f, 0.15f)));
        tracks[BLIP] = build(concat(tone(1200, 800, 40, 0.18f, 0), tone(800, 1300, 50, 0.18f, 0)));
        tracks[SPIN] = build(concat(tone(300, 900, 250, 0.2f, 0), tone(900, 300, 250, 0.2f, 0), tone(500, 1400, 300, 0.22f, 0)));
        tracks[SNAP] = build(concat(tone(2000, 1800, 18, 0.3f, 0.7f), tone(0.01, 0.01, 30, 0f, 0), tone(1047, 1047, 70, 0.22f, 0), tone(1568, 1568, 160, 0.22f, 0)));
        tracks[START] = build(concat(tone(659, 659, 70, 0.26f, 0), tone(831, 831, 70, 0.26f, 0), tone(988, 988, 70, 0.26f, 0), tone(1319, 1319, 170, 0.26f, 0)));
        tracks[WOBBLE] = build(concat(tone(600, 500, 60, 0.18f, 0), tone(500, 620, 60, 0.18f, 0), tone(620, 480, 60, 0.18f, 0), tone(480, 560, 90, 0.18f, 0)));
        tracks[BLINK] = build(tone(1800, 2200, 18, 0.06f, 0));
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
