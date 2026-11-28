package com.jack.tvhshoot;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int SHOOT = 0, POP = 1, POWER = 2, BOMB = 3, SHIELD = 4, HURT = 5, WARN = 6, START = 7, CLEAR = 8,
            OVER = 9, CLICK = 10, THUNK = 11, BIG = 12, JOIN = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[SHOOT] = build(tone(980, 640, 40, 0.07f, 0));
        tracks[POP] = build(concat(tone(700, 1100, 50, 0.2f, 0.25f), tone(1568, 1760, 70, 0.14f, 0)));
        tracks[POWER] = build(concat(tone(523, 523, 60, 0.24f, 0), tone(784, 784, 60, 0.24f, 0), tone(1047, 1047, 60, 0.24f, 0), tone(1319, 1568, 160, 0.24f, 0)));
        tracks[BOMB] = build(concat(tone(900, 200, 320, 0.3f, 0.75f), tone(180, 120, 260, 0.22f, 0.6f)));
        tracks[SHIELD] = build(concat(tone(1319, 1175, 90, 0.2f, 0.1f), tone(988, 880, 160, 0.16f, 0.1f)));
        tracks[HURT] = build(concat(tone(620, 480, 120, 0.24f, 0.1f), tone(440, 330, 240, 0.22f, 0.05f)));
        tracks[WARN] = build(concat(tone(660, 660, 160, 0.2f, 0), tone(880, 880, 160, 0.2f, 0), tone(660, 660, 160, 0.2f, 0), tone(880, 880, 220, 0.2f, 0)));
        tracks[START] = build(concat(tone(523, 523, 80, 0.28f, 0), tone(622, 622, 80, 0.28f, 0), tone(784, 784, 80, 0.28f, 0), tone(1047, 1047, 200, 0.28f, 0)));
        tracks[CLEAR] = build(concat(tone(784, 784, 100, 0.28f, 0), tone(932, 932, 100, 0.28f, 0), tone(1047, 1047, 100, 0.28f, 0), tone(1245, 1245, 100, 0.28f, 0), tone(1568, 1568, 360, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(784, 784, 140, 0.26f, 0), tone(698, 698, 140, 0.26f, 0), tone(784, 784, 140, 0.26f, 0), tone(1047, 1047, 380, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[THUNK] = build(tone(240, 180, 40, 0.16f, 0.4f));
        tracks[BIG] = build(concat(tone(400, 900, 160, 0.3f, 0.5f), tone(1047, 1047, 80, 0.26f, 0), tone(1319, 1319, 80, 0.26f, 0), tone(1568, 1568, 80, 0.26f, 0), tone(2093, 2093, 260, 0.26f, 0)));
        tracks[JOIN] = build(concat(tone(880, 880, 70, 0.24f, 0), tone(1175, 1175, 120, 0.24f, 0)));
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
