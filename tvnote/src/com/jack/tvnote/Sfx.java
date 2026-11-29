package com.jack.tvnote;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都很轻，答错的声音也是软软的。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, RIGHT = 2, OOPS = 3, STAR = 4, FANFARE = 5, START = 6, WHOOSH = 7, POP = 8, TICK = 9, STICKER = 10;
    /** NOTE + i：钢琴键的音（i = 0..7 依次是 do re mi fa sol la si 高音do，do = C4 = 261.63Hz）。 */
    static final int NOTE = 11;
    /** 一样高的两个音：短的和长的，用来分辨“长短音”。 */
    static final int LS = NOTE + 8;
    /** 长短音：pi = 0..2（mi sol si 三种高度），isLong 表示长的那个。 */
    static int longShort(int pi, boolean isLong) { return LS + pi * 2 + (isLong ? 1 : 0); }
    static final int[] LS_KEY = {2, 4, 6};
    static final float SHORT_SEC = 0.17f, LONG_SEC = 0.95f;
    private static final int RATE = 22050;
    /** 白键相对 C4 的半音数：C D E F G A B C。 */
    static final int[] SEMI = {0, 2, 4, 5, 7, 9, 11, 12};
    /** 每个键的频率（Hz）。 */
    static double hz(int key) { return 261.6256 * Math.pow(2, SEMI[key] / 12.0); }
    private final AudioTrack[] tracks = new AudioTrack[LS + 6];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(660, 720, 26, 0.09f, 0));
        tracks[RIGHT] = build(concat(tone(784, 784, 70, 0.24f, 0), tone(1047, 1047, 70, 0.24f, 0), tone(1319, 1319, 150, 0.22f, 0)));
        tracks[OOPS] = build(concat(tone(440, 400, 110, 0.14f, 0), tone(392, 370, 170, 0.12f, 0)));
        tracks[STAR] = build(concat(tone(1568, 1568, 50, 0.2f, 0), tone(2093, 2093, 140, 0.18f, 0)));
        tracks[FANFARE] = build(concat(tone(659, 659, 90, 0.24f, 0), tone(784, 784, 90, 0.24f, 0), tone(988, 988, 90, 0.24f, 0),
                tone(1319, 1319, 120, 0.24f, 0), tone(988, 988, 80, 0.2f, 0), tone(1319, 1319, 300, 0.24f, 0)));
        tracks[START] = build(concat(tone(587, 587, 70, 0.22f, 0), tone(740, 740, 70, 0.22f, 0), tone(880, 880, 160, 0.22f, 0)));
        tracks[WHOOSH] = build(tone(300, 900, 260, 0.12f, 0.6f));
        tracks[POP] = build(tone(520, 980, 55, 0.14f, 0));
        tracks[TICK] = build(tone(1750, 1750, 18, 0.14f, 0));
        tracks[STICKER] = build(concat(tone(1175, 1175, 60, 0.2f, 0), tone(1568, 1568, 60, 0.2f, 0), tone(1760, 1760, 60, 0.2f, 0), tone(2349, 2349, 200, 0.18f, 0)));
        for (int i = 0; i < 8; i++) tracks[NOTE + i] = build(piano(hz(i), 720, 0.34f));
        for (int i = 0; i < 3; i++) {
            tracks[LS + i * 2] = build(flute(hz(LS_KEY[i]), (int) (SHORT_SEC * 1000), 0.26f));
            tracks[LS + i * 2 + 1] = build(flute(hz(LS_KEY[i]), (int) (LONG_SEC * 1000), 0.26f));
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

    /** 弹第 key 个白键。 */
    void note(int key) { play(NOTE + Math.max(0, Math.min(7, key))); }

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

    /** 钢琴一样的音：基音加几个泛音，音头清脆，慢慢衰减。 */
    static short[] piano(double f, int ms, float vol) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double p1 = 0, p2 = 0, p3 = 0, p4 = 0;
        int attack = RATE * 3 / 1000;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            p1 += 2 * Math.PI * f / RATE; p2 += 4 * Math.PI * f / RATE; p3 += 6 * Math.PI * f / RATE; p4 += 8 * Math.PI * f / RATE;
            double s = Math.sin(p1) + 0.5 * Math.sin(p2) * Math.exp(-3.0 * t) + 0.22 * Math.sin(p3) * Math.exp(-5.0 * t) + 0.08 * Math.sin(p4) * Math.exp(-8.0 * t);
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.4 * t);
            double tail = Math.min(1.0, (n - i) / (double) (RATE * 60 / 1000));
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * tail * vol * 0.6)) * Short.MAX_VALUE);
        }
        return out;
    }

    /** 平平的长音（像笛子）：音量不衰减，用来比长短。 */
    static short[] flute(double f, int ms, float vol) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double p = 0;
        int attack = RATE * 14 / 1000, rel = RATE * 40 / 1000;
        for (int i = 0; i < n; i++) {
            p += 2 * Math.PI * f / RATE;
            double s = Math.sin(p) + 0.25 * Math.sin(2 * p);
            double env = Math.min(1.0, i / (double) attack) * Math.min(1.0, (n - i) / (double) rel);
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * vol * 0.8)) * Short.MAX_VALUE);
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
