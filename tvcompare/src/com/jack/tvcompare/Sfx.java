package com.jack.tvcompare;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都很轻，答错的声音也是软软的。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, RIGHT = 2, OOPS = 3, STAR = 4, FANFARE = 5, START = 6, WHOOSH = 7, POP = 8, TICK = 9, STICKER = 10;
    /** COUNT + i：数数用的一串往上走的音（i = 0..11）。 */
    static final int COUNT = 11;
    private static final int RATE = 22050;
    /** 整体音高系数：每个游戏不一样，听起来不会都是同一串音。 */
    private static final double K = 0.891;
    private static final int[] SCALE = {0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19};
    private final AudioTrack[] tracks = new AudioTrack[COUNT + SCALE.length];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(660, 720, 26, 0.09f, 0));
        tracks[RIGHT] = build(concat(tone(K * 784, K * 784, 70, 0.24f, 0), tone(K * 1047, K * 1047, 70, 0.24f, 0), tone(K * 1319, K * 1319, 150, 0.22f, 0)));
        tracks[OOPS] = build(concat(tone(440, 400, 110, 0.14f, 0), tone(392, 370, 170, 0.12f, 0)));
        tracks[STAR] = build(concat(tone(K * 1568, K * 1568, 50, 0.2f, 0), tone(K * 2093, K * 2093, 140, 0.18f, 0)));
        tracks[FANFARE] = build(concat(tone(K * 659, K * 659, 90, 0.24f, 0), tone(K * 784, K * 784, 90, 0.24f, 0), tone(K * 988, K * 988, 90, 0.24f, 0),
                tone(K * 1319, K * 1319, 120, 0.24f, 0), tone(K * 988, K * 988, 80, 0.2f, 0), tone(K * 1319, K * 1319, 300, 0.24f, 0)));
        tracks[START] = build(concat(tone(K * 587, K * 587, 70, 0.22f, 0), tone(K * 740, K * 740, 70, 0.22f, 0), tone(K * 880, K * 880, 160, 0.22f, 0)));
        tracks[WHOOSH] = build(tone(300, 900, 260, 0.12f, 0.6f));
        tracks[POP] = build(tone(520, 980, 55, 0.14f, 0));
        tracks[TICK] = build(tone(1750, 1750, 18, 0.14f, 0));
        tracks[STICKER] = build(concat(tone(K * 1175, K * 1175, 60, 0.2f, 0), tone(K * 1568, K * 1568, 60, 0.2f, 0), tone(K * 1760, K * 1760, 60, 0.2f, 0), tone(K * 2349, K * 2349, 200, 0.18f, 0)));
        for (int i = 0; i < SCALE.length; i++) {
            double f = 523.25 * Math.pow(2, SCALE[i] / 12.0);
            tracks[COUNT + i] = build(tone(f, f, 110, 0.2f, 0));
        }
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

    /** 数到第 n 个（从 0 开始）时的音，越数越高。 */
    void count(int n) { play(COUNT + Math.max(0, Math.min(SCALE.length - 1, n))); }

    void release() { for (AudioTrack t : tracks) if (t != null) t.release(); }

    static short[] tone(double f0, double f1, int ms, float vol, float noise) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0, lp = 0;
        java.util.Random rnd = new java.util.Random(ms * 31L + (long) f0);
        int attack = Math.max(1, RATE * 4 / 1000);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (f0 + (f1 - f0) * t) / RATE;
            double s = Math.sin(phase) * 0.85 + Math.sin(phase * 2) * 0.15;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.3;
            s = s * (1 - noise) + lp * 1.6 * noise;
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.2 * t);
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
