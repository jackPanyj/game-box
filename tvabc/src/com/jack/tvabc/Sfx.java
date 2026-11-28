package com.jack.tvabc;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的音效（不带音频文件）。
 * 没有字母读音，所以每个字母配一段自己的“节奏小哔声”：音高、拍数、节奏型都不一样，
 * 字母的哔声按需合成，只占一个 AudioTrack（避免一次开太多音轨）。
 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, GOOD = 2, TRY = 3, START = 4, WIN = 5, POP = 6, PICK = 7, DROP = 8, CHUG = 9, STAR = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];
    private AudioTrack letter;
    private int letterId = -1;

    // 五声音阶（C D E G A 两个八度），每个字母一个起始音
    private static final int[] SCALE = {0, 2, 4, 7, 9, 12, 14, 16, 19, 21, 24};

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(660, 740, 30, 0.10f, 0));
        tracks[GOOD] = build(concat(tone(784, 784, 70, 0.26f, 0), tone(988, 988, 70, 0.26f, 0), tone(1319, 1319, 160, 0.26f, 0)));
        tracks[TRY] = build(concat(tone(440, 420, 90, 0.18f, 0), tone(392, 370, 140, 0.16f, 0)));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(740, 740, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 180, 0.26f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.26f, 0), tone(988, 988, 110, 0.26f, 0), tone(1175, 1175, 110, 0.26f, 0),
                tone(988, 988, 110, 0.26f, 0), tone(1175, 1175, 110, 0.26f, 0), tone(1568, 1568, 360, 0.26f, 0)));
        tracks[POP] = build(concat(tone(900, 1700, 50, 0.22f, 0.3f), tone(1700, 1200, 60, 0.12f, 0.2f)));
        tracks[PICK] = build(tone(520, 900, 80, 0.2f, 0));
        tracks[DROP] = build(concat(tone(700, 500, 60, 0.22f, 0.2f), tone(1046, 1046, 90, 0.2f, 0)));
        tracks[CHUG] = build(concat(tone(180, 150, 90, 0.2f, 0.7f), silence(60), tone(180, 150, 90, 0.2f, 0.7f), silence(60),
                tone(880, 880, 120, 0.2f, 0), tone(740, 740, 260, 0.2f, 0)));
        tracks[STAR] = build(concat(tone(1568, 1568, 50, 0.2f, 0), tone(2093, 2093, 120, 0.2f, 0)));
    }

    /** 字母 i 的节奏有几拍（画面上的小圆点跟着跳）。 */
    static int beats(int i) { return 1 + i % 3; }

    /** 每一拍开始的时间（秒），和合成的节奏一致。 */
    static float beatAt(int i, int b) {
        int type = (i / 3) % 3;
        if (type == 1) return b * 0.13f;          // 短短长：拍子挤在一起
        return b * 0.17f;
    }

    void play(int id) {
        AudioTrack t = id >= 0 && id < tracks.length ? tracks[id] : null;
        replay(t);
    }

    void playLetter(int i) {
        if (i != letterId) {
            if (letter != null) letter.release();
            letter = build(letterPcm(i));
            letterId = i;
        }
        replay(letter);
    }

    private static void replay(AudioTrack t) {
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
        if (letter != null) { letter.release(); letter = null; }
    }

    /** 字母的节奏哔声：type 0 平拍同音，type 1 短短长，type 2 一拍比一拍高。 */
    private static short[] letterPcm(int i) {
        int n = beats(i), type = (i / 3) % 3;
        double base = 523.25 * Math.pow(2, SCALE[i % SCALE.length] / 12.0);
        short[][] parts = new short[n * 2][];
        for (int b = 0; b < n; b++) {
            double f = base;
            int ms = 120, gap = 50;
            if (type == 1) { ms = b == n - 1 ? 220 : 80; gap = 50; }
            if (type == 2) f = base * Math.pow(2, b * 4 / 12.0);
            if (type == 0 && b == n - 1 && n > 1) f = base * 1.5;   // 最后一拍跳到五度音
            parts[b * 2] = tone(f, f * 1.01, ms, 0.24f, 0);
            parts[b * 2 + 1] = silence(gap);
        }
        return concat(parts);
    }

    static short[] silence(int ms) { return new short[RATE * ms / 1000]; }

    static short[] tone(double f0, double f1, int ms, float vol, float noise) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0, lp = 0;
        java.util.Random rnd = new java.util.Random(ms * 31L + (long) f0);
        int attack = Math.max(1, RATE * 4 / 1000);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (f0 + (f1 - f0) * t) / RATE;
            double s = Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.15 + Math.sin(phase * 3) * 0.05;
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.35;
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
