package com.jack.tvrungun;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都偏轻。 */
final class Sfx {
    static final int SHOT = 0, SPREAD = 1, LASER = 2, HOMING = 3, POP = 4, HIT = 5, JUMP = 6, PICKUP = 7, HURT = 8,
            BOSS = 9, BOSSDOWN = 10, START = 11, CLEAR = 12, OVER = 13, CLICK = 14, ESHOT = 15, JOIN = 16, THUD = 17, ANGRY = 18;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[19];

    Sfx() {
        tracks[SHOT] = build(tone(900, 1300, 45, 0.09f, 0));
        tracks[SPREAD] = build(concat(tone(700, 1100, 35, 0.09f, 0), tone(1000, 1400, 35, 0.07f, 0)));
        tracks[LASER] = build(tone(1500, 1100, 40, 0.06f, 0.25f));
        tracks[HOMING] = build(tone(1200, 1800, 50, 0.08f, 0));
        tracks[POP] = build(concat(tone(400, 900, 50, 0.26f, 0.2f), tone(1319, 1568, 70, 0.18f, 0)));
        tracks[HIT] = build(tone(600, 500, 25, 0.10f, 0.4f));
        tracks[JUMP] = build(tone(380, 760, 90, 0.16f, 0));
        tracks[PICKUP] = build(concat(tone(784, 784, 60, 0.24f, 0), tone(988, 988, 60, 0.24f, 0), tone(1319, 1319, 140, 0.24f, 0)));
        tracks[HURT] = build(concat(tone(520, 360, 120, 0.24f, 0.1f), tone(400, 300, 140, 0.18f, 0)));
        tracks[BOSS] = build(concat(tone(440, 440, 160, 0.22f, 0), tone(330, 330, 160, 0.22f, 0), tone(440, 440, 160, 0.22f, 0), tone(330, 330, 260, 0.22f, 0)));
        tracks[BOSSDOWN] = build(concat(tone(523, 523, 90, 0.28f, 0), tone(659, 659, 90, 0.28f, 0), tone(784, 784, 90, 0.28f, 0),
                tone(1047, 1047, 90, 0.28f, 0), tone(1319, 1319, 300, 0.28f, 0)));
        tracks[START] = build(concat(tone(392, 392, 80, 0.26f, 0), tone(523, 523, 80, 0.26f, 0), tone(659, 659, 80, 0.26f, 0), tone(784, 784, 200, 0.26f, 0)));
        tracks[CLEAR] = build(concat(tone(659, 659, 110, 0.28f, 0), tone(784, 784, 110, 0.28f, 0), tone(988, 988, 110, 0.28f, 0), tone(1319, 1319, 420, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 160, 0.24f, 0), tone(587, 587, 160, 0.24f, 0), tone(523, 523, 160, 0.24f, 0), tone(659, 659, 340, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[ESHOT] = build(tone(320, 220, 70, 0.10f, 0.15f));
        tracks[JOIN] = build(concat(tone(880, 880, 70, 0.24f, 0), tone(1175, 1175, 140, 0.24f, 0)));
        tracks[THUD] = build(tone(160, 70, 180, 0.34f, 0.5f));
        tracks[ANGRY] = build(concat(tone(300, 500, 120, 0.22f, 0.1f), tone(300, 520, 160, 0.22f, 0.1f)));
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
