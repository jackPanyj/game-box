package com.jack.tvhanoi;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, LIFT = 2, DROP = 3, BUMP = 4, TICK = 5, START = 6, WIN = 7;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[8];

    Sfx() {
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[MOVE] = build(tone(760, 840, 20, 0.08f, 0));
        tracks[LIFT] = build(tone(330, 784, 110, 0.18f, 0));
        tracks[DROP] = build(concat(tone(700, 380, 60, 0.2f, 0.1f), tone(420, 400, 50, 0.1f, 0)));
        tracks[BUMP] = build(concat(tone(260, 220, 60, 0.16f, 0.4f), tone(220, 180, 70, 0.14f, 0.4f)));
        tracks[TICK] = build(tone(1250, 1250, 18, 0.07f, 0));
        tracks[START] = build(concat(tone(523, 523, 80, 0.24f, 0), tone(698, 698, 80, 0.24f, 0), tone(880, 880, 80, 0.24f, 0), tone(1047, 1047, 180, 0.24f, 0)));
        tracks[WIN] = build(concat(tone(784, 784, 110, 0.24f, 0), tone(1047, 1047, 110, 0.24f, 0), tone(1319, 1319, 110, 0.24f, 0), tone(1568, 1568, 380, 0.24f, 0)));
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
