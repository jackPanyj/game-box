package com.jack.tvstack;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int DROP = 0, PERFECT = 1, CUT = 2, MISS = 3, START = 4, OVER = 5, CLICK = 6, GROW = 7, HEART = 8;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[9];

    Sfx() {
        tracks[DROP] = build(tone(180, 90, 90, 0.42f, 0.35f));
        tracks[PERFECT] = build(concat(tone(1319, 1319, 50, 0.24f, 0), tone(1760, 1760, 140, 0.22f, 0)));
        tracks[CUT] = build(tone(900, 300, 110, 0.12f, 0.8f));
        tracks[MISS] = build(concat(tone(440, 330, 160, 0.26f, 0), tone(330, 220, 280, 0.24f, 0)));
        tracks[START] = build(concat(tone(587, 587, 70, 0.28f, 0), tone(740, 740, 70, 0.28f, 0), tone(880, 880, 70, 0.28f, 0), tone(1175, 1175, 160, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(880, 880, 110, 0.28f, 0), tone(740, 740, 110, 0.28f, 0), tone(988, 988, 110, 0.28f, 0), tone(1175, 1175, 340, 0.28f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[GROW] = build(concat(tone(988, 1319, 80, 0.24f, 0), tone(1568, 1976, 120, 0.22f, 0)));
        tracks[HEART] = build(concat(tone(660, 520, 120, 0.22f, 0), tone(520, 600, 160, 0.2f, 0)));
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
