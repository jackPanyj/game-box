package com.jack.tvrock;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int FIRE = 0, BIG = 1, MID = 2, SMALL = 3, OUCH = 4, WARP = 5, UFO = 6, SHIELD = 7,
            WAVE = 8, START = 9, OVER = 10, CLICK = 11, LIFE = 12, BONUS = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[FIRE] = build(tone(1300, 900, 50, 0.12f, 0));
        tracks[BIG] = build(concat(tone(220, 120, 160, 0.3f, 0.6f), tone(990, 1320, 80, 0.14f, 0)));
        tracks[MID] = build(concat(tone(330, 180, 120, 0.26f, 0.5f), tone(1175, 1568, 70, 0.14f, 0)));
        tracks[SMALL] = build(concat(tone(500, 300, 70, 0.22f, 0.4f), tone(1568, 2093, 70, 0.14f, 0)));
        tracks[OUCH] = build(concat(tone(600, 380, 160, 0.26f, 0.2f), tone(380, 220, 300, 0.24f, 0.3f)));
        tracks[WARP] = build(concat(tone(400, 1600, 160, 0.18f, 0), tone(1600, 600, 160, 0.16f, 0)));
        tracks[UFO] = build(concat(tone(520, 780, 150, 0.1f, 0), tone(780, 520, 150, 0.1f, 0)));
        tracks[SHIELD] = build(concat(tone(1200, 700, 90, 0.2f, 0.1f), tone(900, 1300, 110, 0.18f, 0)));
        tracks[WAVE] = build(concat(tone(622, 622, 90, 0.24f, 0), tone(784, 784, 90, 0.24f, 0), tone(932, 932, 90, 0.24f, 0), tone(1245, 1245, 220, 0.24f, 0)));
        tracks[START] = build(concat(tone(466, 466, 80, 0.26f, 0), tone(622, 622, 80, 0.26f, 0), tone(784, 784, 80, 0.26f, 0), tone(932, 932, 180, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(932, 932, 120, 0.26f, 0), tone(784, 784, 120, 0.26f, 0), tone(932, 932, 120, 0.26f, 0), tone(1245, 1245, 380, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[LIFE] = build(concat(tone(880, 880, 70, 0.22f, 0), tone(1175, 1175, 70, 0.22f, 0), tone(1760, 1760, 160, 0.22f, 0)));
        tracks[BONUS] = build(concat(tone(1047, 1047, 60, 0.24f, 0), tone(1319, 1319, 60, 0.24f, 0), tone(1568, 1568, 60, 0.24f, 0), tone(2093, 2093, 180, 0.24f, 0)));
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
