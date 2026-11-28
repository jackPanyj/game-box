package com.jack.tvroll;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都压得很轻。 */
final class Sfx {
    static final int ROLL = 0, BUMP = 1, PUSH = 2, LAND = 3, JELLY = 4, ICE = 5, FAN = 6, SWITCH = 7,
            KEY = 8, LOCK = 9, WIN = 10, CLICK = 11, UNDO = 12, HINT = 13, START = 14, STAR = 15;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[16];

    Sfx() {
        tracks[ROLL] = build(tone(330, 360, 45, 0.10f, 0.2f));
        tracks[BUMP] = build(tone(160, 120, 90, 0.20f, 0.4f));
        tracks[PUSH] = build(concat(tone(140, 110, 70, 0.24f, 0.6f), tone(220, 200, 40, 0.10f, 0.3f)));
        tracks[LAND] = build(tone(200, 90, 80, 0.24f, 0.5f));
        tracks[JELLY] = build(concat(tone(420, 700, 60, 0.18f, 0), tone(700, 380, 90, 0.16f, 0)));
        tracks[ICE] = build(tone(1800, 900, 160, 0.08f, 0.85f));
        tracks[FAN] = build(tone(240, 520, 220, 0.10f, 0.7f));
        tracks[SWITCH] = build(concat(tone(900, 900, 30, 0.2f, 0), tone(660, 660, 60, 0.2f, 0), tone(990, 990, 140, 0.2f, 0)));
        tracks[KEY] = build(concat(tone(1319, 1319, 50, 0.2f, 0), tone(1760, 1760, 50, 0.2f, 0), tone(2349, 2349, 120, 0.18f, 0)));
        tracks[LOCK] = build(concat(tone(300, 260, 60, 0.24f, 0.5f), tone(784, 784, 70, 0.2f, 0), tone(1175, 1175, 140, 0.2f, 0)));
        tracks[WIN] = build(concat(tone(659, 659, 100, 0.26f, 0), tone(831, 831, 100, 0.26f, 0), tone(988, 988, 100, 0.26f, 0),
                tone(1319, 1319, 160, 0.26f, 0), tone(1109, 1109, 90, 0.22f, 0), tone(1319, 1319, 360, 0.26f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[UNDO] = build(tone(900, 450, 110, 0.14f, 0));
        tracks[HINT] = build(concat(tone(1568, 1568, 70, 0.16f, 0), tone(2093, 2093, 160, 0.14f, 0)));
        tracks[START] = build(concat(tone(440, 440, 80, 0.24f, 0), tone(554, 554, 80, 0.24f, 0), tone(659, 659, 80, 0.24f, 0), tone(880, 880, 200, 0.24f, 0)));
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
