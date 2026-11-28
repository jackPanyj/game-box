package com.jack.tvbomb;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int START = 0, OVER = 1, CLICK = 2, PLACE = 3, BOOM = 4, CRATE = 5, ITEM = 6, POP = 7, OUCH = 8, DOOR = 9, CLEAR = 10, BONK = 11, TICK = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[START] = build(concat(tone(440, 440, 80, 0.28f, 0), tone(554, 554, 80, 0.28f, 0), tone(659, 659, 80, 0.28f, 0), tone(880, 880, 180, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 120, 0.26f, 0), tone(554, 554, 120, 0.26f, 0), tone(659, 659, 120, 0.26f, 0), tone(880, 880, 320, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[PLACE] = build(tone(300, 220, 60, 0.22f, 0.2f));
        tracks[BOOM] = build(concat(tone(160, 60, 260, 0.42f, 0.85f), tone(90, 50, 160, 0.2f, 0.9f)));
        tracks[CRATE] = build(tone(500, 260, 90, 0.18f, 0.7f));
        tracks[ITEM] = build(concat(tone(880, 880, 60, 0.26f, 0), tone(1175, 1175, 60, 0.26f, 0), tone(1760, 1760, 150, 0.26f, 0)));
        tracks[POP] = build(concat(tone(700, 1400, 70, 0.26f, 0), tone(1568, 1568, 90, 0.2f, 0)));
        tracks[OUCH] = build(concat(tone(600, 420, 150, 0.24f, 0), tone(440, 300, 280, 0.22f, 0)));
        tracks[DOOR] = build(concat(tone(523, 523, 70, 0.26f, 0), tone(784, 784, 70, 0.26f, 0), tone(1047, 1047, 200, 0.26f, 0)));
        tracks[CLEAR] = build(concat(tone(659, 659, 90, 0.28f, 0), tone(880, 880, 90, 0.28f, 0), tone(1109, 1109, 90, 0.28f, 0), tone(1319, 1319, 90, 0.28f, 0), tone(1760, 1760, 280, 0.26f, 0)));
        tracks[BONK] = build(concat(tone(400, 600, 60, 0.22f, 0), tone(600, 400, 80, 0.2f, 0)));
        tracks[TICK] = build(tone(1300, 1300, 18, 0.07f, 0));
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
