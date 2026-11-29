package com.jack.tvcarrot;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int PULL1 = 0, PULL2 = 1, STUCK = 2, SLIP = 3, FREE = 4, COUNT = 5, GO = 6, POP = 7, WIN = 8,
            CLICK = 9, MOVE = 10, THUD = 11, CHEER = 12, TRY = 13, START = 14;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[15];

    Sfx() {
        // 每按一下「啵」一声：1P 高一点、2P 低一点，小朋友听得出是谁在拔
        tracks[PULL1] = build(concat(tone(520, 760, 45, 0.16f, 0.35f), tone(900, 900, 25, 0.08f, 0)));
        tracks[PULL2] = build(concat(tone(380, 560, 45, 0.17f, 0.35f), tone(660, 660, 25, 0.08f, 0)));
        tracks[STUCK] = build(concat(tone(300, 300, 90, 0.2f, 0), tone(250, 250, 160, 0.18f, 0)));
        tracks[SLIP] = build(tone(700, 260, 220, 0.16f, 0.15f));
        tracks[FREE] = build(concat(tone(784, 784, 60, 0.18f, 0), tone(1175, 1175, 120, 0.18f, 0)));
        tracks[COUNT] = build(tone(660, 660, 140, 0.2f, 0));
        tracks[GO] = build(concat(tone(990, 990, 80, 0.22f, 0), tone(1320, 1320, 220, 0.22f, 0)));
        tracks[POP] = build(concat(tone(200, 120, 70, 0.3f, 0.6f), tone(500, 1500, 180, 0.2f, 0), tone(1760, 1760, 120, 0.14f, 0)));
        tracks[WIN] = build(concat(tone(698, 698, 100, 0.22f, 0), tone(880, 880, 100, 0.22f, 0), tone(1047, 1047, 100, 0.22f, 0),
                tone(1397, 1397, 120, 0.22f, 0), tone(1047, 1047, 90, 0.2f, 0), tone(1397, 1397, 380, 0.22f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(700, 780, 24, 0.1f, 0));
        tracks[THUD] = build(concat(tone(160, 90, 110, 0.32f, 0.5f), tone(600, 900, 60, 0.1f, 0), tone(900, 700, 60, 0.1f, 0)));
        tracks[CHEER] = build(concat(tone(1047, 1047, 70, 0.18f, 0), tone(1319, 1319, 70, 0.18f, 0), tone(1568, 1568, 200, 0.18f, 0)));
        tracks[TRY] = build(concat(tone(784, 784, 140, 0.18f, 0), tone(698, 698, 140, 0.18f, 0), tone(784, 784, 140, 0.18f, 0), tone(1047, 1047, 320, 0.18f, 0)));
        tracks[START] = build(concat(tone(698, 698, 70, 0.2f, 0), tone(880, 880, 70, 0.2f, 0), tone(1047, 1047, 160, 0.2f, 0)));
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
