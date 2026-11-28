package com.jack.tvpenalty;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int KICK = 0, NET = 1, SAVE = 2, POST = 3, CHEER = 4, AWW = 5, WHISTLE = 6, LOCK = 7, MOVE = 8, START = 9, OVER = 10, CLICK = 11, DIVE = 12, TICK = 13, WIN = 14;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[15];

    Sfx() {
        tracks[KICK] = build(concat(tone(160, 90, 60, 0.32f, 0.5f), tone(90, 70, 50, 0.2f, 0.8f)));
        tracks[NET] = build(tone(300, 180, 260, 0.2f, 0.85f));
        tracks[SAVE] = build(concat(tone(220, 160, 60, 0.3f, 0.6f), tone(660, 520, 120, 0.18f, 0)));
        tracks[POST] = build(concat(tone(1500, 1450, 40, 0.24f, 0.1f), tone(1100, 1000, 220, 0.18f, 0.05f)));
        tracks[CHEER] = build(concat(tone(800, 1000, 500, 0.16f, 0.95f), tone(1000, 900, 600, 0.12f, 0.95f)));
        tracks[AWW] = build(concat(tone(600, 500, 300, 0.12f, 0.9f), tone(500, 380, 400, 0.1f, 0.9f)));
        tracks[WHISTLE] = build(concat(tone(2300, 2350, 120, 0.16f, 0.05f), tone(2300, 2400, 260, 0.16f, 0.05f)));
        tracks[LOCK] = build(concat(tone(880, 880, 40, 0.22f, 0), tone(1320, 1320, 60, 0.2f, 0)));
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
        tracks[START] = build(concat(tone(523, 523, 80, 0.26f, 0), tone(698, 698, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1047, 1047, 200, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(698, 698, 120, 0.26f, 0), tone(880, 880, 120, 0.26f, 0), tone(1047, 1047, 120, 0.26f, 0), tone(1397, 1397, 360, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[DIVE] = build(tone(400, 200, 160, 0.16f, 0.7f));
        tracks[TICK] = build(tone(1500, 1500, 25, 0.18f, 0));
        tracks[WIN] = build(concat(tone(784, 784, 100, 0.26f, 0), tone(988, 988, 100, 0.26f, 0), tone(1175, 1175, 100, 0.26f, 0), tone(1568, 1568, 100, 0.26f, 0), tone(1976, 1976, 320, 0.24f, 0)));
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
