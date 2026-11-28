package com.jack.tvreversi;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int MOVE = 0, PLACE = 1, FLIP = 2, PASS = 3, WIN = 4, LOSE = 5, UNDO = 6, CLICK = 7, START = 8, COUNT = 9, HINT = 10;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        tracks[MOVE] = build(tone(820, 860, 18, 0.07f, 0));
        tracks[PLACE] = build(concat(tone(380, 280, 26, 0.32f, 0.65f), tone(220, 190, 70, 0.16f, 0.2f)));
        // 翻面：轻轻往上滑的一声
        tracks[FLIP] = build(tone(700, 1250, 55, 0.12f, 0.1f));
        tracks[PASS] = build(concat(tone(523, 523, 120, 0.18f, 0), tone(440, 440, 200, 0.18f, 0)));
        tracks[WIN] = build(concat(tone(554, 554, 110, 0.26f, 0), tone(659, 659, 110, 0.26f, 0), tone(880, 880, 110, 0.26f, 0), tone(1109, 1109, 420, 0.26f, 0)));
        tracks[LOSE] = build(concat(tone(659, 659, 160, 0.2f, 0), tone(587, 587, 160, 0.2f, 0), tone(740, 740, 320, 0.2f, 0)));
        tracks[UNDO] = build(tone(900, 450, 120, 0.16f, 0));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(440, 440, 90, 0.26f, 0), tone(554, 554, 90, 0.26f, 0), tone(659, 659, 180, 0.26f, 0)));
        tracks[COUNT] = build(tone(1200, 1300, 28, 0.13f, 0));
        tracks[HINT] = build(concat(tone(1568, 1568, 50, 0.12f, 0), tone(2093, 2093, 90, 0.12f, 0)));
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
