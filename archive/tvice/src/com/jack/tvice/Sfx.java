package com.jack.tvice;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int SLIDE = 0, STOP = 1, FISH = 2, PUSH = 3, SPLASH = 4, UNDO = 5, BUMP = 6, CLICK = 7, START = 8, WIN = 9, TURN = 10, FILL = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[SLIDE] = build(tone(900, 500, 160, 0.08f, 0.85f));       // 嗖——
        tracks[STOP] = build(tone(260, 200, 60, 0.14f, 0.5f));          // 噗 一下停住
        tracks[FISH] = build(concat(tone(1319, 1319, 50, 0.2f, 0), tone(1760, 1760, 110, 0.18f, 0)));
        tracks[PUSH] = build(concat(tone(300, 260, 50, 0.2f, 0.4f), tone(700, 400, 120, 0.08f, 0.8f)));
        tracks[SPLASH] = build(tone(700, 200, 300, 0.16f, 0.9f));
        tracks[UNDO] = build(tone(700, 500, 70, 0.12f, 0));
        tracks[BUMP] = build(tone(200, 170, 70, 0.14f, 0.35f));
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.16f, 0));
        tracks[START] = build(concat(tone(784, 784, 80, 0.24f, 0), tone(988, 988, 80, 0.24f, 0), tone(1175, 1175, 80, 0.24f, 0), tone(1568, 1568, 200, 0.22f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 90, 0.24f, 0), tone(988, 988, 90, 0.24f, 0), tone(1175, 1175, 90, 0.24f, 0), tone(1568, 1568, 90, 0.24f, 0), tone(1976, 1976, 400, 0.2f, 0)));
        tracks[TURN] = build(tone(1000, 1400, 40, 0.1f, 0));
        tracks[FILL] = build(concat(tone(500, 300, 120, 0.14f, 0.8f), tone(880, 1175, 120, 0.14f, 0)));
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
