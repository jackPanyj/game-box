package com.jack.tvbakery;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, STIR = 2, BEAT = 3, OVEN = 4, DING = 5, SQUISH = 6, STICK = 7, CHEER = 8, NOPE = 9, CAMERA = 10, STEP = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(660, 720, 22, 0.07f, 0));
        tracks[STIR] = build(tone(300, 220, 80, 0.14f, 0.75f));
        tracks[BEAT] = build(concat(tone(880, 880, 40, 0.16f, 0), tone(1320, 1320, 70, 0.14f, 0)));
        tracks[OVEN] = build(concat(tone(180, 200, 120, 0.12f, 0.5f), tone(200, 180, 120, 0.1f, 0.5f)));
        tracks[DING] = build(concat(tone(1760, 1760, 260, 0.2f, 0), tone(2637, 2637, 200, 0.1f, 0)));
        tracks[SQUISH] = build(tone(240, 380, 50, 0.1f, 0.4f));
        tracks[STICK] = build(concat(tone(700, 1100, 45, 0.18f, 0), tone(1400, 1400, 50, 0.1f, 0)));
        tracks[CHEER] = build(concat(tone(659, 659, 90, 0.2f, 0), tone(831, 831, 90, 0.2f, 0), tone(988, 988, 90, 0.2f, 0), tone(1319, 1319, 300, 0.2f, 0)));
        tracks[NOPE] = build(concat(tone(392, 349, 90, 0.15f, 0), tone(330, 294, 140, 0.13f, 0)));
        tracks[CAMERA] = build(concat(tone(3000, 2000, 25, 0.12f, 0.9f), tone(1500, 1200, 60, 0.1f, 0.9f)));
        tracks[STEP] = build(concat(tone(523, 523, 70, 0.16f, 0), tone(784, 784, 120, 0.16f, 0)));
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
