package com.jack.tvbilliards;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLACK = 0, SOFT = 1, CUSHION = 2, POT = 3, CUE = 4, CLICK = 5, START = 6, WIN = 7, FOUL = 8, TURN = 9, MOVE = 10, NICE = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLACK] = build(concat(tone(2400, 2100, 18, 0.30f, 0.35f), tone(1500, 1400, 30, 0.12f, 0.2f)));
        tracks[SOFT] = build(tone(2000, 1900, 16, 0.13f, 0.3f));
        tracks[CUSHION] = build(tone(180, 120, 70, 0.22f, 0.5f));
        tracks[POT] = build(concat(tone(420, 300, 60, 0.22f, 0.3f), tone(160, 110, 140, 0.26f, 0.2f)));
        tracks[CUE] = build(concat(tone(900, 700, 14, 0.24f, 0.6f), tone(300, 240, 40, 0.14f, 0.3f)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[START] = build(concat(tone(622, 622, 90, 0.26f, 0), tone(784, 784, 90, 0.26f, 0), tone(932, 932, 90, 0.26f, 0), tone(1245, 1245, 200, 0.26f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.28f, 0), tone(932, 932, 110, 0.28f, 0), tone(1175, 1175, 110, 0.28f, 0), tone(1568, 1568, 400, 0.28f, 0)));
        tracks[FOUL] = build(concat(tone(520, 470, 120, 0.2f, 0), tone(440, 400, 200, 0.2f, 0)));
        tracks[TURN] = build(concat(tone(880, 880, 60, 0.18f, 0), tone(1175, 1175, 90, 0.18f, 0)));
        tracks[MOVE] = build(tone(900, 950, 12, 0.05f, 0));
        tracks[NICE] = build(concat(tone(1047, 1047, 60, 0.24f, 0), tone(1319, 1319, 60, 0.24f, 0), tone(1568, 1568, 140, 0.24f, 0)));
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
