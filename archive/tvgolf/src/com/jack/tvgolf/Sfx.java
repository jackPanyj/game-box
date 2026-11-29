package com.jack.tvgolf;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int PUTT = 0, WALL = 1, BOING = 2, CUP = 3, HIO = 4, SPLASH = 5, PIPE = 6, CLICK = 7, START = 8, MOVE = 9, TURN = 10, OVER = 11, LIP = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[PUTT] = build(concat(tone(900, 600, 18, 0.30f, 0.5f), tone(520, 480, 50, 0.16f, 0)));
        tracks[WALL] = build(tone(320, 240, 45, 0.20f, 0.45f));
        tracks[BOING] = build(concat(tone(380, 760, 70, 0.22f, 0), tone(760, 520, 90, 0.16f, 0)));
        tracks[CUP] = build(concat(tone(260, 180, 60, 0.26f, 0.3f), tone(988, 988, 70, 0.22f, 0), tone(1319, 1319, 140, 0.22f, 0)));
        tracks[HIO] = build(concat(tone(220, 160, 60, 0.26f, 0.3f), tone(784, 784, 90, 0.26f, 0), tone(988, 988, 90, 0.26f, 0), tone(1175, 1175, 90, 0.26f, 0),
                tone(1568, 1568, 120, 0.26f, 0), tone(1319, 1319, 90, 0.24f, 0), tone(1568, 1568, 120, 0.26f, 0), tone(2093, 2093, 320, 0.26f, 0)));
        tracks[SPLASH] = build(concat(tone(600, 200, 160, 0.26f, 0.85f), tone(300, 160, 160, 0.14f, 0.7f)));
        tracks[PIPE] = build(tone(300, 900, 140, 0.18f, 0.1f));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 180, 0.26f, 0)));
        tracks[MOVE] = build(tone(760, 820, 22, 0.10f, 0));
        tracks[TURN] = build(concat(tone(660, 660, 70, 0.22f, 0), tone(880, 880, 120, 0.22f, 0)));
        tracks[OVER] = build(concat(tone(698, 698, 120, 0.26f, 0), tone(880, 880, 120, 0.26f, 0), tone(1047, 1047, 120, 0.26f, 0), tone(1397, 1397, 420, 0.26f, 0)));
        tracks[LIP] = build(concat(tone(500, 420, 60, 0.16f, 0), tone(420, 330, 90, 0.14f, 0)));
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
