package com.jack.tvtangram;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都压得很轻。 */
final class Sfx {
    static final int MOVE = 0, TURN = 1, FLIP = 2, PICK = 3, SNAP = 4, YAY = 5, WIN = 6, HINT = 7, START = 8,
            CLICK = 9, BUMP = 10, STAR = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[MOVE] = build(tone(820, 880, 18, 0.07f, 0.1f));
        tracks[TURN] = build(concat(tone(560, 700, 50, 0.13f, 0.05f), tone(700, 640, 40, 0.08f, 0)));
        tracks[FLIP] = build(tone(400, 1000, 130, 0.12f, 0.2f));
        tracks[PICK] = build(concat(tone(880, 880, 40, 0.14f, 0), tone(1175, 1175, 70, 0.12f, 0)));
        tracks[SNAP] = build(concat(tone(300, 220, 40, 0.22f, 0.5f), tone(1175, 1175, 60, 0.18f, 0), tone(1568, 1568, 140, 0.16f, 0)));
        tracks[YAY] = build(concat(tone(587, 587, 80, 0.2f, 0), tone(740, 740, 80, 0.2f, 0), tone(880, 880, 80, 0.2f, 0), tone(1175, 1175, 220, 0.2f, 0)));
        tracks[WIN] = build(concat(tone(587, 587, 110, 0.24f, 0), tone(659, 659, 110, 0.24f, 0), tone(880, 880, 110, 0.24f, 0),
                tone(988, 988, 160, 0.24f, 0), tone(880, 880, 100, 0.2f, 0), tone(1175, 1175, 380, 0.24f, 0)));
        tracks[HINT] = build(concat(tone(1319, 1319, 70, 0.15f, 0), tone(1760, 1760, 160, 0.13f, 0)));
        tracks[START] = build(concat(tone(440, 440, 80, 0.22f, 0), tone(587, 587, 80, 0.22f, 0), tone(740, 740, 80, 0.22f, 0), tone(880, 880, 200, 0.22f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[BUMP] = build(tone(180, 140, 90, 0.18f, 0.4f));
        tracks[STAR] = build(concat(tone(1760, 1760, 40, 0.16f, 0), tone(2637, 2637, 110, 0.14f, 0)));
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
