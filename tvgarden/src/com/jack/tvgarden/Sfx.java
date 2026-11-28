package com.jack.tvgarden;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int PLANT = 0, SHOOT = 1, HIT = 2, POP = 3, COLLECT = 4, MISS = 5, MUNCH = 6, ROLL = 7, BOOM = 8,
            WAVE = 9, START = 10, WIN = 11, LOSE = 12, CLICK = 13, MOVE = 14, ICE = 15, GONE = 16;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[17];

    Sfx() {
        tracks[PLANT] = build(concat(tone(220, 330, 50, 0.22f, 0.4f), tone(660, 880, 70, 0.18f, 0)));
        tracks[SHOOT] = build(tone(420, 260, 45, 0.12f, 0.2f));
        tracks[HIT] = build(tone(300, 180, 40, 0.14f, 0.5f));
        tracks[POP] = build(concat(tone(700, 1100, 50, 0.2f, 0), tone(1320, 1760, 90, 0.18f, 0)));
        tracks[COLLECT] = build(concat(tone(988, 988, 45, 0.16f, 0), tone(1480, 1480, 90, 0.16f, 0)));
        tracks[MISS] = build(tone(260, 200, 110, 0.15f, 0.3f));
        tracks[MUNCH] = build(tone(160, 120, 60, 0.12f, 0.7f));
        tracks[ROLL] = build(concat(tone(120, 180, 200, 0.22f, 0.6f), tone(180, 260, 300, 0.2f, 0.5f)));
        tracks[BOOM] = build(concat(tone(140, 60, 260, 0.38f, 0.8f), tone(880, 1320, 120, 0.16f, 0)));
        tracks[WAVE] = build(concat(tone(523, 523, 120, 0.22f, 0), tone(523, 523, 120, 0.22f, 0), tone(784, 784, 260, 0.24f, 0)));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 180, 0.26f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.28f, 0), tone(988, 988, 110, 0.28f, 0), tone(1175, 1175, 110, 0.28f, 0), tone(1568, 1568, 120, 0.28f, 0), tone(1175, 1175, 90, 0.24f, 0), tone(1568, 1568, 360, 0.28f, 0)));
        tracks[LOSE] = build(concat(tone(523, 523, 160, 0.24f, 0), tone(466, 466, 160, 0.24f, 0), tone(440, 440, 340, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[MOVE] = build(tone(760, 820, 18, 0.07f, 0));
        tracks[ICE] = build(concat(tone(1800, 2400, 40, 0.1f, 0), tone(2600, 2200, 60, 0.08f, 0)));
        tracks[GONE] = build(concat(tone(500, 300, 90, 0.18f, 0.2f), tone(300, 200, 120, 0.14f, 0.3f)));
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
