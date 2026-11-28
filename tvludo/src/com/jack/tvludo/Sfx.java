package com.jack.tvludo;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都比较轻。 */
final class Sfx {
    static final int MOVE = 0, ROLL = 1, DICE = 2, HOP = 3, LAUNCH = 4, CAPTURE = 5, JUMP = 6, FLY = 7, HOME = 8, WIN = 9, CLICK = 10, START = 11, SIX = 12, BAD = 13;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[14];

    Sfx() {
        tracks[MOVE] = build(tone(820, 860, 18, 0.07f, 0));
        // 摇骰子：几下噼里啪啦
        tracks[ROLL] = build(concat(tone(700, 500, 25, 0.16f, 0.8f), tone(600, 450, 25, 0.12f, 0.8f), tone(800, 520, 25, 0.14f, 0.8f), tone(650, 480, 25, 0.1f, 0.8f)));
        tracks[DICE] = build(concat(tone(380, 300, 30, 0.3f, 0.7f), tone(240, 200, 60, 0.14f, 0.3f)));
        tracks[HOP] = build(tone(620, 820, 45, 0.14f, 0));
        tracks[LAUNCH] = build(concat(tone(523, 784, 90, 0.22f, 0), tone(784, 1175, 110, 0.2f, 0)));
        tracks[CAPTURE] = build(concat(tone(900, 500, 120, 0.2f, 0.2f), tone(400, 300, 120, 0.16f, 0.3f)));
        tracks[JUMP] = build(concat(tone(660, 990, 70, 0.2f, 0), tone(990, 1320, 80, 0.18f, 0)));
        tracks[FLY] = build(tone(400, 1600, 380, 0.18f, 0.1f));
        tracks[HOME] = build(concat(tone(1047, 1047, 70, 0.22f, 0), tone(1319, 1319, 70, 0.22f, 0), tone(1568, 1568, 70, 0.22f, 0), tone(2093, 2093, 180, 0.22f, 0)));
        tracks[WIN] = build(concat(tone(587, 587, 110, 0.24f, 0), tone(740, 740, 110, 0.24f, 0), tone(880, 880, 110, 0.24f, 0), tone(1175, 1175, 460, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(392, 392, 80, 0.24f, 0), tone(494, 494, 80, 0.24f, 0), tone(587, 587, 80, 0.24f, 0), tone(784, 784, 180, 0.24f, 0)));
        tracks[SIX] = build(concat(tone(1175, 1175, 60, 0.2f, 0), tone(1568, 1568, 120, 0.2f, 0)));
        tracks[BAD] = build(tone(260, 210, 90, 0.16f, 0.4f));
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
