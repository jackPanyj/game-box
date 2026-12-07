package com.jack.tvsprint;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int STEP = 0, JUMP = 1, LAND = 2, KNOCK = 3, CLICK = 4, READY = 5, GO = 6, FINISH = 7, MEDAL = 8, CHEER = 9, MOVE = 10, FOUL = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[STEP] = build(tone(260, 200, 28, 0.13f, 0.5f));
        tracks[JUMP] = build(tone(500, 1100, 120, 0.2f, 0));
        tracks[LAND] = build(tone(200, 120, 90, 0.24f, 0.6f));
        tracks[KNOCK] = build(concat(tone(700, 500, 50, 0.2f, 0.4f), tone(300, 220, 120, 0.18f, 0.4f)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[READY] = build(tone(784, 784, 120, 0.22f, 0));
        tracks[GO] = build(concat(tone(1175, 1175, 60, 0.28f, 0.1f), tone(1568, 1568, 240, 0.28f, 0)));
        tracks[FINISH] = build(concat(tone(1175, 1175, 70, 0.26f, 0), tone(1480, 1480, 70, 0.26f, 0), tone(1760, 1760, 200, 0.26f, 0)));
        tracks[MEDAL] = build(concat(tone(587, 587, 120, 0.28f, 0), tone(740, 740, 120, 0.28f, 0), tone(880, 880, 120, 0.28f, 0), tone(1175, 1175, 460, 0.28f, 0)));
        tracks[CHEER] = build(concat(tone(500, 900, 140, 0.12f, 0.8f), tone(900, 650, 320, 0.1f, 0.85f)));
        tracks[MOVE] = build(tone(700, 760, 20, 0.08f, 0));
        tracks[FOUL] = build(concat(tone(520, 470, 120, 0.2f, 0), tone(440, 400, 200, 0.2f, 0)));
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
