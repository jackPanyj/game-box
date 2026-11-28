package com.jack.tvhoop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int SHOOT = 0, SWISH = 1, RIM = 2, BOARD = 3, MISS = 4, FIRE = 5, BUZZER = 6, TICK = 7, START = 8, OVER = 9, CLICK = 10, BOUNCE = 11, LEVEL = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[SHOOT] = build(tone(300, 520, 90, 0.2f, 0.4f));
        tracks[SWISH] = build(concat(tone(2000, 1200, 180, 0.14f, 0.95f), tone(1047, 1047, 60, 0.18f, 0), tone(1568, 1568, 140, 0.18f, 0)));
        tracks[RIM] = build(concat(tone(1200, 1150, 40, 0.24f, 0.1f), tone(900, 860, 160, 0.16f, 0.05f)));
        tracks[BOARD] = build(tone(180, 130, 90, 0.28f, 0.5f));
        tracks[MISS] = build(concat(tone(440, 400, 140, 0.18f, 0), tone(392, 330, 220, 0.18f, 0)));
        tracks[FIRE] = build(concat(tone(300, 1200, 260, 0.16f, 0.6f), tone(1319, 1319, 80, 0.2f, 0), tone(1760, 1760, 160, 0.2f, 0)));
        tracks[BUZZER] = build(tone(220, 210, 600, 0.22f, 0.25f));
        tracks[TICK] = build(tone(1600, 1600, 25, 0.2f, 0));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 200, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(880, 880, 120, 0.26f, 0), tone(1109, 1109, 120, 0.26f, 0), tone(1319, 1319, 120, 0.26f, 0), tone(1760, 1760, 360, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[BOUNCE] = build(tone(150, 110, 70, 0.26f, 0.4f));
        tracks[LEVEL] = build(concat(tone(659, 659, 70, 0.24f, 0), tone(988, 988, 70, 0.24f, 0), tone(1319, 1319, 200, 0.24f, 0)));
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
