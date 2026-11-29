package com.jack.tvquiz;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, BUZZ1 = 2, BUZZ2 = 3, OPEN = 4, RIGHT = 5, WRONG = 6, PASS = 7, START = 8,
            WIN = 9, TICK = 10, QUESTION = 11, CHEER = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(660, 760, 30, 0.12f, 0));
        // 抢答铃：1P 低一点的「叮咚」，2P 高一点的「叮叮」
        tracks[BUZZ1] = build(concat(tone(988, 988, 70, 0.24f, 0), tone(1319, 1319, 160, 0.22f, 0)));
        tracks[BUZZ2] = build(concat(tone(1175, 1175, 70, 0.24f, 0), tone(1568, 1568, 160, 0.22f, 0)));
        tracks[OPEN] = build(concat(tone(1760, 1760, 40, 0.14f, 0), tone(2349, 2349, 90, 0.12f, 0)));
        tracks[RIGHT] = build(concat(tone(784, 784, 70, 0.22f, 0), tone(988, 988, 70, 0.22f, 0), tone(1175, 1175, 70, 0.22f, 0), tone(1568, 1568, 220, 0.22f, 0)));
        tracks[WRONG] = build(concat(tone(420, 360, 140, 0.16f, 0.05f), tone(380, 330, 180, 0.14f, 0.05f)));   // 轻轻的「嗯～」，不刺耳
        tracks[PASS] = build(tone(500, 900, 140, 0.15f, 0.2f));
        tracks[START] = build(concat(tone(659, 659, 80, 0.22f, 0), tone(831, 831, 80, 0.22f, 0), tone(988, 988, 80, 0.22f, 0), tone(1319, 1319, 220, 0.22f, 0)));
        tracks[WIN] = build(concat(tone(988, 988, 90, 0.22f, 0), tone(1245, 1245, 90, 0.22f, 0), tone(1480, 1480, 90, 0.22f, 0), tone(1976, 1976, 120, 0.22f, 0),
                tone(1480, 1480, 90, 0.22f, 0), tone(1976, 1976, 380, 0.22f, 0)));
        tracks[TICK] = build(tone(1100, 1100, 18, 0.1f, 0));
        tracks[QUESTION] = build(concat(tone(500, 900, 90, 0.12f, 0.6f), tone(1319, 1319, 70, 0.16f, 0)));
        tracks[CHEER] = build(concat(tone(1319, 1319, 50, 0.14f, 0), tone(1760, 1760, 50, 0.14f, 0), tone(2093, 2093, 120, 0.12f, 0)));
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
