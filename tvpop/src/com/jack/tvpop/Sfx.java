package com.jack.tvpop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int START = 0, CLEAR = 1, OVER = 2, CLICK = 3, MOVE = 4, POP = 5, BIG = 6, NOPE = 7, LAND = 8, TARGET = 9, BONUS = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        tracks[START] = build(concat(tone(587, 587, 70, 0.26f, 0), tone(740, 740, 70, 0.26f, 0), tone(880, 880, 70, 0.26f, 0), tone(1175, 1175, 170, 0.26f, 0)));
        tracks[CLEAR] = build(concat(tone(784, 784, 90, 0.26f, 0), tone(988, 988, 90, 0.26f, 0), tone(1319, 1319, 90, 0.26f, 0), tone(1175, 1175, 90, 0.26f, 0), tone(1568, 1568, 320, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 130, 0.24f, 0), tone(587, 587, 130, 0.24f, 0), tone(659, 659, 130, 0.24f, 0), tone(880, 880, 320, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(820, 880, 22, 0.08f, 0));
        tracks[POP] = build(concat(tone(1200, 1600, 40, 0.24f, 0.15f), tone(1800, 1800, 40, 0.14f, 0)));
        tracks[BIG] = build(concat(tone(1047, 1400, 50, 0.24f, 0.15f), tone(1319, 1319, 50, 0.22f, 0), tone(1568, 1568, 50, 0.22f, 0), tone(2093, 2093, 140, 0.2f, 0)));
        tracks[NOPE] = build(concat(tone(330, 300, 60, 0.14f, 0), tone(330, 300, 60, 0.14f, 0)));
        tracks[LAND] = build(tone(420, 300, 50, 0.16f, 0.3f));
        tracks[TARGET] = build(concat(tone(1047, 1047, 70, 0.24f, 0), tone(1319, 1319, 70, 0.24f, 0), tone(1568, 1568, 70, 0.24f, 0), tone(2093, 2093, 70, 0.24f, 0), tone(2637, 2637, 200, 0.2f, 0)));
        tracks[BONUS] = build(tone(1568, 1760, 40, 0.16f, 0));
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
