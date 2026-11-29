package com.jack.tvtrace;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都很轻。 */
final class Sfx {
    static final int TICK = 0, STROKE = 1, STAR = 2, START = 3, MOVE = 4, OPEN = 5, BUMP = 6, CLICK = 7, DEMO = 8;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[9];

    Sfx() {
        tracks[TICK] = build(tone(1320, 1480, 30, 0.08f, 0));   // 描线时轻轻的嘀嗒
        tracks[STROKE] = build(concat(tone(784, 784, 70, 0.2f, 0), tone(1175, 1175, 130, 0.18f, 0)));
        tracks[STAR] = build(concat(tone(523, 523, 100, 0.22f, 0), tone(659, 659, 100, 0.22f, 0), tone(784, 784, 100, 0.22f, 0),
                tone(1047, 1047, 100, 0.22f, 0), tone(1319, 1319, 100, 0.22f, 0), tone(1568, 1568, 340, 0.22f, 0)));
        tracks[START] = build(tone(660, 880, 70, 0.17f, 0));
        tracks[MOVE] = build(tone(880, 960, 26, 0.11f, 0));
        tracks[OPEN] = build(concat(tone(659, 659, 60, 0.22f, 0), tone(988, 988, 150, 0.22f, 0)));
        tracks[BUMP] = build(tone(170, 120, 50, 0.14f, 0.3f));
        tracks[CLICK] = build(tone(1350, 1350, 22, 0.18f, 0));
        tracks[DEMO] = build(concat(tone(988, 988, 60, 0.14f, 0), tone(784, 784, 60, 0.14f, 0), tone(988, 988, 120, 0.14f, 0)));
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
