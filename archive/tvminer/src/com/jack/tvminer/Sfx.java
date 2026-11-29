package com.jack.tvminer;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int SHOOT = 0, CLINK = 1, THUNK = 2, GEM = 3, COIN = 4, PUFF = 5, BAG = 6, TICK = 7, START = 8, WIN = 9, TRY = 10, CLICK = 11, BUY = 12, EMPTY = 13, MOVE = 14;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[15];

    Sfx() {
        tracks[SHOOT] = build(tone(500, 1100, 90, 0.14f, 0.5f));
        tracks[CLINK] = build(concat(tone(1500, 1400, 40, 0.24f, 0.1f), tone(1100, 1000, 90, 0.16f, 0)));
        tracks[THUNK] = build(tone(160, 110, 110, 0.4f, 0.55f));
        tracks[GEM] = build(concat(tone(1568, 1568, 50, 0.22f, 0), tone(2093, 2093, 50, 0.22f, 0), tone(2637, 2637, 140, 0.2f, 0)));
        tracks[COIN] = build(concat(tone(988, 988, 50, 0.24f, 0), tone(1319, 1319, 160, 0.24f, 0)));
        tracks[PUFF] = build(tone(220, 60, 260, 0.38f, 0.92f));
        tracks[BAG] = build(concat(tone(784, 784, 60, 0.24f, 0), tone(988, 988, 60, 0.24f, 0), tone(1175, 1175, 60, 0.24f, 0), tone(988, 988, 60, 0.2f, 0), tone(1568, 1568, 140, 0.24f, 0)));
        tracks[TICK] = build(tone(1600, 1600, 25, 0.2f, 0));
        tracks[START] = build(concat(tone(440, 440, 80, 0.28f, 0), tone(523, 523, 80, 0.28f, 0), tone(659, 659, 80, 0.28f, 0), tone(880, 880, 180, 0.28f, 0)));
        tracks[WIN] = build(concat(tone(659, 659, 100, 0.28f, 0), tone(784, 784, 100, 0.28f, 0), tone(1047, 1047, 100, 0.28f, 0), tone(1319, 1319, 120, 0.28f, 0), tone(1047, 1047, 80, 0.26f, 0), tone(1319, 1319, 360, 0.28f, 0)));
        tracks[TRY] = build(concat(tone(523, 494, 160, 0.24f, 0), tone(440, 466, 300, 0.22f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[BUY] = build(concat(tone(1175, 1175, 50, 0.24f, 0), tone(1568, 1568, 60, 0.24f, 0), tone(2349, 2349, 120, 0.2f, 0)));
        tracks[EMPTY] = build(concat(tone(420, 300, 80, 0.2f, 0), tone(300, 360, 90, 0.16f, 0)));
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
    }

    void play(int id) { play(id, 1f); }

    /** rate：1 = 原调，大于 1 音调变高（连续完美时用）。 */
    void play(int id, float rate) {
        AudioTrack t = id >= 0 && id < tracks.length ? tracks[id] : null;
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.setPlaybackRate((int) (RATE * rate));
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
