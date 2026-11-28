package com.jack.tvpicross;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：涂格是轻轻的“啵”，一行对上了是两声叮。 */
final class Sfx {
    static final int FILL = 0, ERASE = 1, MARK = 2, MOVE = 3, LINE = 4, WRONG = 5, WIN = 6, CLICK = 7, OPEN = 8, REVEAL = 9;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[10];

    Sfx() {
        tracks[FILL] = build(tone(620, 820, 55, 0.16f, 0));
        tracks[ERASE] = build(tone(520, 360, 60, 0.12f, 0.3f));
        tracks[MARK] = build(concat(tone(900, 900, 25, 0.1f, 0), tone(700, 700, 35, 0.1f, 0)));
        tracks[MOVE] = build(tone(760, 800, 18, 0.06f, 0));
        tracks[LINE] = build(concat(tone(1047, 1047, 50, 0.18f, 0), tone(1397, 1397, 90, 0.18f, 0)));
        tracks[WRONG] = build(concat(tone(330, 300, 90, 0.16f, 0), tone(262, 250, 120, 0.14f, 0)));
        tracks[WIN] = build(concat(tone(831, 831, 110, 0.24f, 0), tone(1047, 1047, 110, 0.24f, 0), tone(1245, 1245, 110, 0.24f, 0), tone(1661, 1661, 420, 0.24f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[OPEN] = build(concat(tone(698, 698, 60, 0.2f, 0), tone(1047, 1047, 110, 0.2f, 0)));
        tracks[REVEAL] = build(tone(1568, 2093, 40, 0.07f, 0));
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
