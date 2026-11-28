package com.jack.tvstepdraw;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, STEP = 2, DONE = 3, FILL = 4, PICK = 5, WIN = 6, AUTO = 7, DRAW = 8, BUMP = 9, OPEN = 10, SAVE = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 20, 0.16f, 0));
        tracks[MOVE] = build(tone(680, 740, 20, 0.07f, 0));
        tracks[STEP] = build(concat(tone(660, 660, 70, 0.18f, 0), tone(880, 880, 110, 0.16f, 0)));
        tracks[DONE] = build(concat(tone(988, 988, 60, 0.2f, 0), tone(1319, 1319, 60, 0.2f, 0), tone(1760, 1760, 150, 0.18f, 0)));
        tracks[FILL] = build(tone(420, 760, 140, 0.18f, 0.15f));
        tracks[PICK] = build(tone(900, 1200, 50, 0.16f, 0));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.22f, 0), tone(988, 988, 110, 0.22f, 0), tone(1175, 1175, 110, 0.22f, 0), tone(1568, 1568, 360, 0.22f, 0)));
        tracks[AUTO] = build(tone(500, 1100, 260, 0.12f, 0.35f));
        tracks[DRAW] = build(tone(1800, 1500, 14, 0.035f, 0.85f));
        tracks[BUMP] = build(tone(240, 200, 70, 0.14f, 0.4f));
        tracks[OPEN] = build(concat(tone(523, 523, 70, 0.2f, 0), tone(784, 784, 130, 0.2f, 0)));
        tracks[SAVE] = build(concat(tone(1047, 1047, 70, 0.2f, 0), tone(1568, 1568, 200, 0.2f, 0)));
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
