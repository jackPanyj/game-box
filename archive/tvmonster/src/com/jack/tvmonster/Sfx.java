package com.jack.tvmonster;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都放得很轻。 */
final class Sfx {
    static final int MOVE = 0, OK = 1, BUMP = 2, TALK = 3, ENCOUNTER = 4, HIT = 5, SUPER = 6, WEAK = 7, HEAL = 8,
            LEVEL = 9, BERRY = 10, FRIEND = 11, SLEEP = 12, DIZZY = 13, BADGE = 14, EVOLVE = 15, WARP = 16, SWISH = 17, BACK = 18;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[19];

    Sfx() {
        tracks[MOVE] = build(tone(700, 760, 22, 0.08f, 0));
        tracks[OK] = build(concat(tone(880, 880, 40, 0.16f, 0), tone(1320, 1320, 60, 0.14f, 0)));
        tracks[BUMP] = build(tone(160, 120, 70, 0.18f, 0.3f));
        tracks[TALK] = build(tone(1200, 1100, 28, 0.08f, 0));
        tracks[ENCOUNTER] = build(concat(tone(523, 523, 60, 0.18f, 0), tone(659, 659, 60, 0.18f, 0), tone(784, 784, 60, 0.18f, 0),
                tone(659, 659, 60, 0.18f, 0), tone(784, 784, 60, 0.18f, 0), tone(1047, 1047, 160, 0.18f, 0)));
        tracks[HIT] = build(concat(tone(300, 160, 70, 0.26f, 0.45f), tone(700, 700, 30, 0.1f, 0)));
        tracks[SUPER] = build(concat(tone(420, 180, 90, 0.3f, 0.5f), tone(1175, 1175, 50, 0.16f, 0), tone(1568, 1568, 90, 0.16f, 0)));
        tracks[WEAK] = build(tone(240, 200, 80, 0.16f, 0.6f));
        tracks[HEAL] = build(concat(tone(784, 784, 70, 0.16f, 0), tone(988, 988, 70, 0.16f, 0), tone(1175, 1175, 70, 0.16f, 0), tone(1568, 1568, 200, 0.14f, 0)));
        tracks[LEVEL] = build(concat(tone(523, 523, 70, 0.18f, 0), tone(659, 659, 70, 0.18f, 0), tone(784, 784, 70, 0.18f, 0), tone(1047, 1047, 70, 0.18f, 0), tone(1319, 1319, 220, 0.18f, 0)));
        tracks[BERRY] = build(concat(tone(500, 900, 70, 0.16f, 0), tone(320, 300, 50, 0.14f, 0.3f), tone(340, 320, 50, 0.14f, 0.3f)));
        tracks[FRIEND] = build(concat(tone(659, 659, 100, 0.18f, 0), tone(831, 831, 100, 0.18f, 0), tone(988, 988, 100, 0.18f, 0), tone(1319, 1319, 320, 0.18f, 0)));
        tracks[SLEEP] = build(concat(tone(660, 440, 220, 0.12f, 0), tone(550, 370, 260, 0.1f, 0)));
        tracks[DIZZY] = build(concat(tone(700, 900, 80, 0.12f, 0), tone(900, 600, 80, 0.12f, 0), tone(700, 900, 80, 0.12f, 0)));
        tracks[BADGE] = build(concat(tone(784, 784, 110, 0.2f, 0), tone(784, 784, 60, 0.2f, 0), tone(1047, 1047, 110, 0.2f, 0),
                tone(988, 988, 110, 0.2f, 0), tone(1175, 1175, 110, 0.2f, 0), tone(1568, 1568, 380, 0.2f, 0)));
        tracks[EVOLVE] = build(concat(tone(400, 1600, 500, 0.12f, 0), tone(1047, 1047, 90, 0.16f, 0), tone(1319, 1319, 90, 0.16f, 0), tone(2093, 2093, 260, 0.14f, 0)));
        tracks[WARP] = build(tone(300, 900, 180, 0.1f, 0.5f));
        tracks[SWISH] = build(tone(900, 400, 120, 0.1f, 0.7f));
        tracks[BACK] = build(tone(900, 600, 40, 0.12f, 0));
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
