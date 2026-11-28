package com.jack.tvtankrpg;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都放得很轻。 */
final class Sfx {
    static final int STEP = 0, BUMP = 1, BLIP = 2, MOVE = 3, OK = 4, CANCEL = 5, GUN = 6, CANNON = 7, HIT = 8, STAR = 9,
            HEAL = 10, LEVEL = 11, COIN = 12, WARP = 13, ALARM = 14, FLEE = 15, WIN = 16, SOFT = 17, ROAR = 18, CHEST = 19,
            OUCH = 20, ENGINE = 21;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[22];

    Sfx() {
        tracks[STEP] = build(tone(180, 140, 30, 0.07f, 0.6f));
        tracks[BUMP] = build(tone(160, 110, 70, 0.14f, 0.4f));
        tracks[BLIP] = build(tone(880, 880, 18, 0.06f, 0));
        tracks[MOVE] = build(tone(700, 760, 22, 0.09f, 0));
        tracks[OK] = build(concat(tone(784, 784, 40, 0.18f, 0), tone(1175, 1175, 70, 0.18f, 0)));
        tracks[CANCEL] = build(concat(tone(660, 660, 40, 0.16f, 0), tone(440, 440, 70, 0.16f, 0)));
        tracks[GUN] = build(concat(tone(900, 500, 30, 0.12f, 0.6f), tone(900, 500, 30, 0.12f, 0.6f), tone(900, 500, 30, 0.12f, 0.6f)));
        tracks[CANNON] = build(concat(tone(140, 60, 220, 0.34f, 0.75f), tone(80, 50, 160, 0.2f, 0.9f)));
        tracks[HIT] = build(concat(tone(300, 160, 60, 0.26f, 0.5f), tone(990, 990, 40, 0.12f, 0)));
        tracks[STAR] = build(concat(tone(1319, 1319, 50, 0.18f, 0), tone(1568, 1568, 50, 0.18f, 0), tone(2093, 2093, 120, 0.16f, 0)));
        tracks[HEAL] = build(concat(tone(523, 659, 90, 0.16f, 0), tone(784, 1047, 160, 0.16f, 0)));
        tracks[LEVEL] = build(concat(tone(523, 523, 90, 0.22f, 0), tone(659, 659, 90, 0.22f, 0), tone(784, 784, 90, 0.22f, 0),
                tone(1047, 1047, 120, 0.22f, 0), tone(784, 784, 80, 0.2f, 0), tone(1047, 1047, 280, 0.22f, 0)));
        tracks[COIN] = build(concat(tone(1568, 1568, 40, 0.16f, 0), tone(2093, 2093, 110, 0.16f, 0)));
        tracks[WARP] = build(tone(300, 900, 220, 0.14f, 0.1f));
        tracks[ALARM] = build(concat(tone(988, 988, 70, 0.2f, 0), tone(784, 784, 70, 0.2f, 0), tone(988, 988, 70, 0.2f, 0), tone(1319, 1319, 140, 0.2f, 0)));
        tracks[FLEE] = build(tone(900, 300, 260, 0.14f, 0.2f));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.24f, 0), tone(988, 988, 110, 0.24f, 0), tone(1175, 1175, 110, 0.24f, 0),
                tone(1568, 1568, 140, 0.24f, 0), tone(1175, 1175, 110, 0.22f, 0), tone(1568, 1568, 360, 0.24f, 0)));
        tracks[SOFT] = build(concat(tone(523, 523, 160, 0.2f, 0), tone(440, 440, 160, 0.2f, 0), tone(392, 392, 160, 0.2f, 0), tone(523, 523, 380, 0.2f, 0)));
        tracks[ROAR] = build(concat(tone(220, 160, 200, 0.24f, 0.4f), tone(260, 180, 260, 0.22f, 0.4f)));
        tracks[CHEST] = build(concat(tone(659, 659, 70, 0.2f, 0), tone(880, 880, 70, 0.2f, 0), tone(1319, 1319, 200, 0.2f, 0)));
        tracks[OUCH] = build(concat(tone(420, 260, 90, 0.22f, 0.45f)));
        tracks[ENGINE] = build(concat(tone(90, 140, 140, 0.16f, 0.5f), tone(140, 120, 120, 0.12f, 0.5f)));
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
