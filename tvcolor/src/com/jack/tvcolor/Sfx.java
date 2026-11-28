package com.jack.tvcolor;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int FILL0 = 0, FILL1 = 1, FILL2 = 2, PICK = 3, UNDO = 4, WIN = 5, MOVE = 6, OPEN = 7, CLEAR = 8, BUMP = 9, CLICK = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        // 涂色：“咕嘟”一声，三个音高轮换
        tracks[FILL0] = build(concat(tone(330, 660, 70, 0.26f, 0), tone(660, 990, 90, 0.2f, 0)));
        tracks[FILL1] = build(concat(tone(392, 784, 70, 0.26f, 0), tone(784, 1175, 90, 0.2f, 0)));
        tracks[FILL2] = build(concat(tone(440, 880, 70, 0.26f, 0), tone(880, 1319, 90, 0.2f, 0)));
        tracks[PICK] = build(tone(1200, 1500, 40, 0.2f, 0));
        tracks[UNDO] = build(tone(800, 450, 110, 0.22f, 0));
        tracks[WIN] = build(concat(tone(523, 523, 110, 0.3f, 0), tone(659, 659, 110, 0.3f, 0), tone(784, 784, 110, 0.3f, 0),
                tone(1047, 1047, 110, 0.3f, 0), tone(1319, 1319, 110, 0.3f, 0), tone(1568, 1568, 380, 0.3f, 0)));
        tracks[MOVE] = build(tone(900, 1000, 28, 0.13f, 0));
        tracks[OPEN] = build(concat(tone(659, 659, 60, 0.26f, 0), tone(988, 988, 140, 0.26f, 0)));
        tracks[CLEAR] = build(tone(1400, 300, 260, 0.2f, 0.6f));
        tracks[BUMP] = build(tone(160, 120, 50, 0.16f, 0.3f));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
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
