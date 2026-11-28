package com.jack.tvflipbook;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得很轻。 */
final class Sfx {
    static final int CLICK = 0, MOVE = 1, ADD = 2, DEL = 3, PICK = 4, PLAY = 5, FLIP = 6, DRAW = 7, BUMP = 8, OPEN = 9, SAVE = 10, UNDO = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[CLICK] = build(tone(1300, 1300, 20, 0.16f, 0));
        tracks[MOVE] = build(tone(680, 740, 20, 0.07f, 0));
        tracks[ADD] = build(concat(tone(700, 900, 60, 0.18f, 0), tone(1200, 1200, 90, 0.16f, 0)));
        tracks[DEL] = build(tone(600, 250, 160, 0.16f, 0.3f));
        tracks[PICK] = build(tone(900, 1200, 50, 0.16f, 0));
        tracks[PLAY] = build(concat(tone(523, 523, 70, 0.2f, 0), tone(659, 659, 70, 0.2f, 0), tone(988, 988, 150, 0.2f, 0)));
        tracks[FLIP] = build(tone(2600, 1400, 30, 0.05f, 0.9f));
        tracks[DRAW] = build(tone(1800, 1500, 14, 0.035f, 0.85f));
        tracks[BUMP] = build(tone(240, 200, 70, 0.14f, 0.4f));
        tracks[OPEN] = build(concat(tone(587, 587, 70, 0.2f, 0), tone(880, 880, 130, 0.2f, 0)));
        tracks[SAVE] = build(concat(tone(1047, 1047, 70, 0.2f, 0), tone(1568, 1568, 200, 0.2f, 0)));
        tracks[UNDO] = build(tone(900, 500, 90, 0.14f, 0));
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
