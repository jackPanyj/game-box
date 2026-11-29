package com.jack.tvsticker;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都很轻。 */
final class Sfx {
    static final int STAMP = 0, PICK = 1, DEL = 2, FLIP = 3, ROT = 4, SIZE = 5, MOVE = 6, OPEN = 7, BUMP = 8, CLICK = 9, SCENE = 10, GRAB = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[STAMP] = build(concat(tone(300, 620, 50, 0.24f, 0.1f), tone(780, 1040, 70, 0.16f, 0)));   // 啪！盖章
        tracks[PICK] = build(tone(1000, 1350, 50, 0.18f, 0));
        tracks[DEL] = build(tone(700, 260, 160, 0.17f, 0.3f));
        tracks[FLIP] = build(concat(tone(660, 990, 50, 0.16f, 0), tone(990, 660, 50, 0.16f, 0)));
        tracks[ROT] = build(tone(500, 900, 90, 0.15f, 0));
        tracks[SIZE] = build(tone(700, 1050, 60, 0.15f, 0));
        tracks[MOVE] = build(tone(880, 960, 26, 0.11f, 0));
        tracks[OPEN] = build(concat(tone(698, 698, 60, 0.22f, 0), tone(1047, 1047, 150, 0.22f, 0)));
        tracks[BUMP] = build(tone(170, 120, 50, 0.14f, 0.3f));
        tracks[CLICK] = build(tone(1350, 1350, 22, 0.18f, 0));
        tracks[SCENE] = build(concat(tone(523, 523, 70, 0.18f, 0), tone(659, 659, 70, 0.18f, 0), tone(880, 880, 160, 0.18f, 0)));
        tracks[GRAB] = build(tone(420, 560, 45, 0.15f, 0));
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
