package com.jack.tvbeatup;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），都是软软的、不刺耳的声音。 */
final class Sfx {
    static final int HIT = 0, HIT3 = 1, POP = 2, JUMP = 3, PICK = 4, HURT = 5, SPIN = 6, GO = 7,
            START = 8, CLEAR = 9, OVER = 10, CLICK = 11, WOOSH = 12, SLAM = 13, BOSS = 14, TOSS = 15, BOX = 16;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[17];

    Sfx() {
        tracks[HIT] = build(concat(tone(320, 180, 45, 0.32f, 0.45f), tone(520, 760, 70, 0.16f, 0)));            // 噗～啵
        tracks[HIT3] = build(concat(tone(240, 120, 70, 0.38f, 0.5f), tone(400, 900, 120, 0.2f, 0)));            // 大一点的啵～嘤
        tracks[POP] = build(concat(tone(880, 880, 40, 0.2f, 0), tone(1175, 1175, 40, 0.2f, 0), tone(1568, 1760, 110, 0.2f, 0)));
        tracks[JUMP] = build(tone(330, 700, 110, 0.18f, 0));
        tracks[PICK] = build(concat(tone(988, 988, 50, 0.22f, 0), tone(1319, 1319, 50, 0.22f, 0), tone(1976, 1976, 120, 0.2f, 0)));
        tracks[HURT] = build(concat(tone(500, 420, 90, 0.22f, 0.1f), tone(420, 330, 140, 0.2f, 0.1f)));
        tracks[SPIN] = build(tone(300, 1200, 380, 0.16f, 0.35f));
        tracks[GO] = build(concat(tone(784, 784, 90, 0.24f, 0), tone(1047, 1047, 160, 0.24f, 0)));
        tracks[START] = build(concat(tone(587, 587, 80, 0.26f, 0), tone(698, 698, 80, 0.26f, 0), tone(880, 880, 80, 0.26f, 0), tone(1175, 1175, 200, 0.26f, 0)));
        tracks[CLEAR] = build(concat(tone(587, 587, 100, 0.26f, 0), tone(740, 740, 100, 0.26f, 0), tone(880, 880, 100, 0.26f, 0),
                tone(1175, 1175, 100, 0.26f, 0), tone(1480, 1480, 380, 0.26f, 0)));
        tracks[OVER] = build(concat(tone(698, 698, 140, 0.24f, 0), tone(587, 587, 140, 0.24f, 0), tone(659, 659, 140, 0.24f, 0), tone(880, 880, 360, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[WOOSH] = build(tone(500, 260, 80, 0.1f, 0.8f));
        tracks[SLAM] = build(concat(tone(160, 70, 200, 0.42f, 0.6f)));
        tracks[BOSS] = build(concat(tone(220, 220, 140, 0.26f, 0.1f), tone(262, 262, 140, 0.26f, 0.1f), tone(330, 330, 280, 0.26f, 0.1f)));
        tracks[TOSS] = build(tone(700, 400, 120, 0.14f, 0.2f));
        tracks[BOX] = build(concat(tone(260, 200, 60, 0.3f, 0.7f), tone(700, 700, 40, 0.12f, 0)));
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
