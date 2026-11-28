package com.jack.tvinvade;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int FIRE = 0, HIT = 1, CHIP = 2, OUCH = 3, SAUCER = 4, BONUS = 5, STEP0 = 6, STEP1 = 7,
            WAVE = 8, START = 9, OVER = 10, CLICK = 11, DROP = 12, LIFE = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[FIRE] = build(tone(980, 1500, 60, 0.13f, 0));
        tracks[HIT] = build(concat(tone(660, 1050, 50, 0.2f, 0), tone(1320, 1760, 80, 0.16f, 0)));
        tracks[CHIP] = build(tone(240, 160, 40, 0.1f, 0.8f));
        tracks[OUCH] = build(concat(tone(600, 400, 140, 0.26f, 0.1f), tone(420, 260, 260, 0.24f, 0.2f)));
        tracks[SAUCER] = build(concat(tone(700, 900, 120, 0.1f, 0), tone(900, 700, 120, 0.1f, 0)));
        tracks[BONUS] = build(concat(tone(1047, 1047, 60, 0.24f, 0), tone(1319, 1319, 60, 0.24f, 0), tone(1568, 1568, 60, 0.24f, 0), tone(2093, 2093, 180, 0.24f, 0)));
        tracks[STEP0] = build(tone(130, 110, 60, 0.14f, 0));
        tracks[STEP1] = build(tone(110, 98, 60, 0.14f, 0));
        tracks[WAVE] = build(concat(tone(659, 659, 90, 0.24f, 0), tone(880, 880, 90, 0.24f, 0), tone(1109, 1109, 90, 0.24f, 0), tone(1319, 1319, 220, 0.24f, 0)));
        tracks[START] = build(concat(tone(440, 440, 80, 0.26f, 0), tone(554, 554, 80, 0.26f, 0), tone(659, 659, 80, 0.26f, 0), tone(880, 880, 180, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(880, 880, 120, 0.26f, 0), tone(740, 740, 120, 0.26f, 0), tone(880, 880, 120, 0.26f, 0), tone(1109, 1109, 380, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[DROP] = build(tone(500, 300, 70, 0.08f, 0));
        tracks[LIFE] = build(concat(tone(880, 880, 70, 0.22f, 0), tone(1175, 1175, 70, 0.22f, 0), tone(1760, 1760, 160, 0.22f, 0)));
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
