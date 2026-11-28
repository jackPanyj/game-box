package com.jack.tvrobot;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都压得很轻。 */
final class Sfx {
    static final int ADD = 0, LOOP = 1, DEL = 2, RUN = 3, STEP = 4, TURN = 5, JUMP = 6, STAR = 7, KEY = 8, GATE = 9,
            BUMP = 10, OOPS = 11, YAY = 12, WIN = 13, HINT = 14, START = 15, CLICK = 16, TICK = 17;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[18];

    Sfx() {
        tracks[ADD] = build(concat(tone(660, 990, 40, 0.18f, 0), tone(1320, 1320, 50, 0.12f, 0)));
        tracks[LOOP] = build(concat(tone(784, 784, 40, 0.16f, 0), tone(988, 988, 40, 0.16f, 0), tone(1175, 1175, 70, 0.16f, 0)));
        tracks[DEL] = build(tone(700, 300, 90, 0.16f, 0.1f));
        tracks[RUN] = build(concat(tone(523, 523, 60, 0.2f, 0), tone(784, 784, 60, 0.2f, 0), tone(1047, 1047, 120, 0.2f, 0)));
        tracks[STEP] = build(concat(tone(420, 520, 50, 0.12f, 0.15f), tone(520, 470, 50, 0.08f, 0.1f)));
        tracks[TURN] = build(tone(500, 760, 90, 0.11f, 0.05f));
        tracks[JUMP] = build(tone(330, 1100, 180, 0.15f, 0));
        tracks[STAR] = build(concat(tone(1568, 1568, 50, 0.17f, 0), tone(2093, 2093, 50, 0.17f, 0), tone(2637, 2637, 130, 0.15f, 0)));
        tracks[KEY] = build(concat(tone(1175, 1175, 50, 0.17f, 0), tone(1760, 1760, 120, 0.15f, 0)));
        tracks[GATE] = build(concat(tone(260, 220, 80, 0.2f, 0.4f), tone(880, 880, 60, 0.16f, 0), tone(1320, 1320, 120, 0.14f, 0)));
        tracks[BUMP] = build(tone(180, 130, 110, 0.2f, 0.4f));
        tracks[OOPS] = build(concat(tone(660, 620, 110, 0.16f, 0), tone(523, 494, 200, 0.16f, 0)));
        tracks[YAY] = build(concat(tone(784, 784, 70, 0.2f, 0), tone(1047, 1047, 70, 0.2f, 0), tone(1319, 1319, 160, 0.2f, 0)));
        tracks[WIN] = build(concat(tone(523, 523, 100, 0.24f, 0), tone(659, 659, 100, 0.24f, 0), tone(784, 784, 100, 0.24f, 0),
                tone(1047, 1047, 160, 0.24f, 0), tone(988, 988, 90, 0.2f, 0), tone(1047, 1047, 360, 0.24f, 0)));
        tracks[HINT] = build(concat(tone(1319, 1319, 70, 0.15f, 0), tone(1760, 1760, 160, 0.13f, 0)));
        tracks[START] = build(concat(tone(392, 392, 80, 0.22f, 0), tone(523, 523, 80, 0.22f, 0), tone(659, 659, 80, 0.22f, 0), tone(784, 784, 200, 0.22f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[TICK] = build(tone(1000, 1100, 18, 0.1f, 0));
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
