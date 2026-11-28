package com.jack.tvhop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int JUMP = 0, COIN = 1, STOMP = 2, SPRING = 3, HURT = 4, CHECK = 5, WIN = 6, OVER = 7, CLICK = 8, START = 9, LAND = 10, MOVE = 11, FALL = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[JUMP] = build(tone(380, 760, 110, 0.22f, 0));
        tracks[COIN] = build(concat(tone(1319, 1319, 45, 0.2f, 0), tone(1976, 1976, 110, 0.2f, 0)));
        tracks[STOMP] = build(concat(tone(320, 160, 60, 0.3f, 0.4f), tone(660, 990, 90, 0.2f, 0)));
        tracks[SPRING] = build(tone(260, 1100, 260, 0.24f, 0));
        tracks[HURT] = build(concat(tone(520, 380, 120, 0.24f, 0.1f), tone(400, 300, 180, 0.22f, 0.1f)));
        tracks[CHECK] = build(concat(tone(784, 784, 70, 0.24f, 0), tone(1047, 1047, 70, 0.24f, 0), tone(1319, 1319, 160, 0.24f, 0)));
        tracks[WIN] = build(concat(tone(698, 698, 90, 0.26f, 0), tone(880, 880, 90, 0.26f, 0), tone(1047, 1047, 90, 0.26f, 0), tone(1397, 1397, 90, 0.26f, 0), tone(1175, 1175, 90, 0.26f, 0), tone(1397, 1397, 320, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(659, 659, 140, 0.24f, 0), tone(587, 587, 140, 0.24f, 0), tone(698, 698, 140, 0.24f, 0), tone(880, 880, 360, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 180, 0.26f, 0)));
        tracks[LAND] = build(tone(180, 120, 50, 0.16f, 0.6f));
        tracks[MOVE] = build(tone(700, 780, 24, 0.1f, 0));
        tracks[FALL] = build(tone(900, 300, 420, 0.2f, 0));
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
