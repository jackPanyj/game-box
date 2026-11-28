package com.jack.tvtank;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.Random;

/** 代码合成的音效：音调 + 噪声（爆炸）。 */
final class Sfx {
    static final int SHOOT = 0, HIT = 1, BOOM = 2, BIG_BOOM = 3, POWER = 4, HURT = 5, BOMB = 6,
            WARN = 7, CLEAR = 8, OVER = 9, START = 10, CLICK = 11, STEEL = 12, BRICK = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[SHOOT] = build(tone(420, 160, 90, 0.3f, 0.5f));
        tracks[STEEL] = build(tone(2000, 1800, 60, 0.2f, 0));
        tracks[BRICK] = build(tone(300, 140, 80, 0.3f, 0.7f));
        tracks[HIT] = build(tone(500, 400, 25, 0.12f, 0.3f));
        tracks[BOOM] = build(tone(220, 60, 260, 0.35f, 0.75f));
        tracks[BIG_BOOM] = build(tone(160, 40, 900, 0.45f, 0.8f));
        tracks[POWER] = build(concat(tone(784, 784, 60, 0.25f, 0), tone(988, 988, 60, 0.25f, 0), tone(1319, 1319, 120, 0.25f, 0)));
        tracks[HURT] = build(tone(440, 120, 400, 0.4f, 0.4f));
        tracks[BOMB] = build(concat(tone(300, 80, 500, 0.45f, 0.6f), tone(80, 40, 400, 0.35f, 0.9f)));
        tracks[WARN] = build(concat(tone(880, 880, 180, 0.25f, 0), tone(660, 660, 180, 0.25f, 0),
                tone(880, 880, 180, 0.25f, 0), tone(660, 660, 180, 0.25f, 0)));
        tracks[CLEAR] = build(concat(tone(523, 523, 110, 0.3f, 0), tone(659, 659, 110, 0.3f, 0), tone(784, 784, 110, 0.3f, 0),
                tone(1047, 1047, 110, 0.3f, 0), tone(1319, 1319, 320, 0.3f, 0)));
        tracks[OVER] = build(concat(tone(392, 392, 200, 0.3f, 0), tone(330, 330, 200, 0.3f, 0), tone(262, 200, 500, 0.3f, 0)));
        tracks[START] = build(concat(tone(523, 523, 80, 0.3f, 0), tone(784, 784, 160, 0.3f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
    }

    void play(int id) {
        AudioTrack t = tracks[id];
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
        }
    }

    void release() {
        for (AudioTrack t : tracks) if (t != null) t.release();
    }

    /** noise：0 = 纯音，1 = 纯噪声。 */
    private static short[] tone(double f0, double f1, int ms, float vol, float noise) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0;
        Random rnd = new Random(ms * 31L + (long) f0);
        int attack = Math.max(1, RATE * 3 / 1000);
        double lp = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (f0 + (f1 - f0) * t) / RATE;
            double s = Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.2;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.35;      // 简单低通，让噪声更像「轰」
            s = s * (1 - noise) + lp * 1.6 * noise;
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.0 * t);
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * vol)) * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] concat(short[]... parts) {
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
