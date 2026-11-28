package com.jack.tvmaze;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int START = 0, OVER = 1, CLICK = 2, MOVE = 3, DOT = 4, DOT2 = 5, POWER = 6, CATCH = 7, OUCH = 8, FRUIT = 9, CLEAR = 10, HOME = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[START] = build(concat(tone(587, 587, 80, 0.28f, 0), tone(740, 740, 80, 0.28f, 0), tone(880, 880, 80, 0.28f, 0), tone(1175, 1175, 160, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(880, 880, 120, 0.26f, 0), tone(740, 740, 120, 0.26f, 0), tone(880, 880, 120, 0.26f, 0), tone(1175, 1175, 320, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[MOVE] = build(tone(620, 700, 18, 0.06f, 0));
        tracks[DOT] = build(tone(900, 1100, 28, 0.09f, 0));
        tracks[DOT2] = build(tone(1100, 1300, 28, 0.09f, 0));
        tracks[POWER] = build(concat(tone(523, 784, 90, 0.26f, 0), tone(659, 1047, 90, 0.26f, 0), tone(784, 1319, 160, 0.26f, 0)));
        tracks[CATCH] = build(concat(tone(1200, 1800, 70, 0.26f, 0), tone(1568, 2093, 120, 0.24f, 0)));
        tracks[OUCH] = build(concat(tone(700, 500, 140, 0.24f, 0), tone(520, 360, 140, 0.22f, 0), tone(380, 260, 260, 0.2f, 0)));
        tracks[FRUIT] = build(concat(tone(1047, 1047, 60, 0.26f, 0), tone(1319, 1319, 60, 0.26f, 0), tone(1760, 1760, 140, 0.26f, 0)));
        tracks[CLEAR] = build(concat(tone(784, 784, 90, 0.28f, 0), tone(988, 988, 90, 0.28f, 0), tone(1175, 1175, 90, 0.28f, 0), tone(1568, 1568, 90, 0.28f, 0), tone(1976, 1976, 280, 0.26f, 0)));
        tracks[HOME] = build(tone(400, 800, 120, 0.14f, 0));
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
