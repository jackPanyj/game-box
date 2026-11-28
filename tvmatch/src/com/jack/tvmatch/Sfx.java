package com.jack.tvmatch;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int MOVE = 0, PICK = 1, DROP = 2, SWAP = 3, BAD = 4, MATCH = 5, FLASH = 8, BOW = 9, SPECIAL = 10,
            SHUFFLE = 11, START = 12, WIN = 13, RETRY = 14, CLICK = 15, STAR = 16;   // MATCH 占 5、6、7（连消越多音越高）
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[17];

    Sfx() {
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
        tracks[PICK] = build(tone(480, 920, 70, 0.2f, 0));                                   // 拿起：往上滑
        tracks[DROP] = build(tone(820, 460, 70, 0.17f, 0));                                  // 放下：往下滑
        tracks[SWAP] = build(tone(340, 620, 60, 0.14f, 0.3f));                               // 交换：嗖
        tracks[BAD] = build(concat(tone(330, 300, 90, 0.22f, 0), tone(250, 220, 150, 0.22f, 0)));   // 换不了：嗯哼
        double[] mul = {1, 1.26, 1.5};
        for (int i = 0; i < 3; i++)   // 消除的“啵”，三档音高
            tracks[MATCH + i] = build(concat(tone(600 * mul[i], 1200 * mul[i], 40, 0.26f, 0.1f), tone(1200 * mul[i], 1200 * mul[i], 70, 0.17f, 0)));
        tracks[FLASH] = build(concat(tone(2200, 600, 170, 0.26f, 0.35f), tone(900, 900, 80, 0.14f, 0)));
        tracks[BOW] = build(concat(tone(1319, 1319, 45, 0.22f, 0), tone(1661, 1661, 45, 0.22f, 0), tone(1976, 1976, 45, 0.22f, 0),
                tone(2637, 2637, 45, 0.22f, 0), tone(1976, 3000, 160, 0.16f, 0.15f)));
        tracks[SPECIAL] = build(concat(tone(880, 880, 50, 0.24f, 0), tone(1109, 1109, 50, 0.24f, 0), tone(1319, 1319, 130, 0.24f, 0)));
        tracks[SHUFFLE] = build(concat(tone(420, 300, 55, 0.16f, 0.8f), tone(520, 380, 55, 0.16f, 0.8f), tone(460, 340, 55, 0.16f, 0.8f),
                tone(600, 420, 55, 0.16f, 0.8f), tone(660, 990, 120, 0.2f, 0)));
        tracks[START] = build(concat(tone(659, 659, 80, 0.3f, 0), tone(831, 831, 80, 0.3f, 0), tone(988, 988, 80, 0.3f, 0), tone(1319, 1319, 180, 0.3f, 0)));
        tracks[WIN] = build(concat(tone(659, 659, 100, 0.3f, 0), tone(831, 831, 100, 0.3f, 0), tone(988, 988, 100, 0.3f, 0),
                tone(1319, 1319, 150, 0.3f, 0), tone(988, 988, 90, 0.28f, 0), tone(1319, 1319, 400, 0.3f, 0)));
        tracks[RETRY] = build(concat(tone(784, 784, 120, 0.26f, 0), tone(659, 659, 120, 0.26f, 0), tone(784, 784, 260, 0.26f, 0)));   // 不难过的“再来”
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[STAR] = build(concat(tone(1568, 1568, 50, 0.25f, 0), tone(2093, 2093, 150, 0.25f, 0)));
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
