package com.jack.tvfish;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CAST = 0, PLOP = 1, BITE = 2, HOOK = 3, TICK = 4, CATCH = 5, NEWFISH = 6, AWAY = 7, CLICK = 8, START = 9, UP = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        tracks[CAST] = build(tone(1200, 500, 120, 0.12f, 0.6f));
        tracks[PLOP] = build(concat(tone(900, 300, 50, 0.24f, 0.3f), tone(500, 200, 120, 0.12f, 0.85f)));
        tracks[BITE] = build(concat(tone(1047, 1047, 40, 0.2f, 0), tone(0, 0, 40, 0f, 0), tone(1047, 1047, 40, 0.2f, 0)));
        tracks[HOOK] = build(concat(tone(660, 990, 70, 0.26f, 0), tone(990, 990, 60, 0.2f, 0)));
        tracks[TICK] = build(tone(1250, 1250, 18, 0.1f, 0));
        tracks[CATCH] = build(concat(tone(784, 784, 80, 0.26f, 0), tone(988, 988, 80, 0.26f, 0), tone(1175, 1175, 80, 0.26f, 0), tone(1568, 1568, 240, 0.26f, 0)));
        tracks[NEWFISH] = build(concat(tone(1047, 1047, 70, 0.24f, 0), tone(1319, 1319, 70, 0.24f, 0), tone(1568, 1568, 70, 0.24f, 0), tone(2093, 2093, 70, 0.24f, 0), tone(1568, 1568, 70, 0.22f, 0), tone(2093, 2093, 300, 0.24f, 0)));
        tracks[AWAY] = build(concat(tone(700, 520, 140, 0.18f, 0), tone(520, 440, 200, 0.16f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[START] = build(concat(tone(622, 622, 90, 0.26f, 0), tone(784, 784, 90, 0.26f, 0), tone(932, 932, 90, 0.26f, 0), tone(1245, 1245, 200, 0.26f, 0)));
        tracks[UP] = build(tone(400, 900, 160, 0.12f, 0.5f));
    }

    void play(int id) { play(id, 1f); }

    /** rate：1 = 原调，大于 1 音调变高（连续完美时用）。 */
    void play(int id, float rate) {
        AudioTrack t = id >= 0 && id < tracks.length ? tracks[id] : null;
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.setPlaybackRate((int) (RATE * rate));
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
