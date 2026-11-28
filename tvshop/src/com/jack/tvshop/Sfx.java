package com.jack.tvshop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, BEEP = 2, COIN = 3, NOTE = 4, RIGHT = 5, OOPS = 6, BACK = 7, BELL = 8, STAR = 9, SLIDE = 10, COUNT = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLICK] = build(tone(1250, 1250, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(640, 700, 22, 0.07f, 0));
        tracks[BEEP] = build(tone(2350, 2350, 110, 0.12f, 0));
        tracks[COIN] = build(concat(tone(2400, 2300, 30, 0.14f, 0), tone(3200, 3100, 90, 0.1f, 0)));
        tracks[NOTE] = build(tone(1800, 900, 70, 0.1f, 0.85f));
        tracks[RIGHT] = build(concat(tone(784, 784, 80, 0.2f, 0), tone(1047, 1047, 80, 0.2f, 0), tone(1319, 1319, 200, 0.2f, 0)));
        tracks[OOPS] = build(concat(tone(440, 400, 90, 0.15f, 0), tone(370, 330, 150, 0.13f, 0)));
        tracks[BACK] = build(tone(900, 500, 70, 0.12f, 0));
        tracks[BELL] = build(concat(tone(1568, 1568, 120, 0.16f, 0), tone(1175, 1175, 220, 0.14f, 0)));
        tracks[STAR] = build(concat(tone(1047, 1047, 70, 0.18f, 0), tone(1319, 1319, 70, 0.18f, 0), tone(1568, 1568, 70, 0.18f, 0), tone(2093, 2093, 260, 0.18f, 0)));
        tracks[SLIDE] = build(tone(300, 600, 80, 0.06f, 0.6f));
        tracks[COUNT] = build(tone(880, 990, 60, 0.15f, 0));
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
