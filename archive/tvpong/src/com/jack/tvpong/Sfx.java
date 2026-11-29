package com.jack.tvpong;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：乒乓的“啵”、撞墙、扣杀、得分。音量都偏轻。 */
final class Sfx {
    static final int PADDLE = 0, WALL = 1, POWER = 2, SCORE = 3, MISS = 4, START = 5, WIN = 6, CHEER = 7, CLICK = 8, SERVE = 9, ARM = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        tracks[PADDLE] = build(concat(tone(620, 520, 45, 0.32f, 0.15f), tone(1240, 1240, 25, 0.1f, 0)));
        tracks[WALL] = build(tone(430, 380, 40, 0.2f, 0.2f));
        tracks[POWER] = build(concat(tone(300, 900, 90, 0.3f, 0.35f), tone(1200, 1500, 90, 0.22f, 0.1f)));
        tracks[SCORE] = build(concat(tone(784, 784, 70, 0.26f, 0), tone(988, 988, 70, 0.26f, 0), tone(1319, 1319, 160, 0.26f, 0)));
        tracks[MISS] = build(concat(tone(523, 494, 120, 0.2f, 0), tone(440, 415, 200, 0.2f, 0)));
        tracks[START] = build(concat(tone(659, 659, 80, 0.28f, 0), tone(831, 831, 80, 0.28f, 0), tone(988, 988, 80, 0.28f, 0), tone(1319, 1319, 200, 0.28f, 0)));
        tracks[WIN] = build(concat(tone(988, 988, 100, 0.28f, 0), tone(1245, 1245, 100, 0.28f, 0), tone(1480, 1480, 100, 0.28f, 0), tone(1976, 1976, 420, 0.28f, 0)));
        tracks[CHEER] = build(concat(tone(659, 659, 110, 0.26f, 0), tone(740, 740, 110, 0.26f, 0), tone(831, 831, 110, 0.26f, 0), tone(988, 988, 360, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[SERVE] = build(tone(900, 1300, 70, 0.16f, 0));
        tracks[ARM] = build(tone(500, 760, 60, 0.12f, 0.2f));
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
