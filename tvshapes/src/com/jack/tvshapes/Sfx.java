package com.jack.tvshapes;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int MOVE = 0, CLICK = 1, PICK = 2, PLOP = 3, BOING = 4, CHEER = 5, POP = 6, START = 7, WIN = 8, VROOM = 9, WHOOSH = 10, SNAP = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[MOVE] = build(tone(620, 680, 22, 0.08f, 0));
        tracks[CLICK] = build(tone(1100, 1100, 22, 0.15f, 0));
        tracks[PICK] = build(tone(420, 760, 90, 0.16f, 0));                       // 拿起来：往上滑
        tracks[PLOP] = build(concat(tone(520, 180, 120, 0.24f, 0.15f), tone(880, 880, 60, 0.12f, 0)));   // 掉进洞里：咕咚
        tracks[BOING] = build(concat(tone(220, 420, 90, 0.16f, 0), tone(420, 260, 90, 0.14f, 0), tone(260, 360, 90, 0.1f, 0)));   // 弹回去：软弹簧
        tracks[CHEER] = build(concat(tone(659, 659, 70, 0.22f, 0), tone(831, 831, 70, 0.22f, 0), tone(988, 988, 70, 0.22f, 0), tone(1319, 1319, 200, 0.2f, 0)));
        tracks[POP] = build(tone(700, 1300, 50, 0.16f, 0.2f));
        tracks[START] = build(concat(tone(440, 440, 80, 0.22f, 0), tone(554, 554, 80, 0.22f, 0), tone(659, 659, 80, 0.22f, 0), tone(880, 880, 170, 0.22f, 0)));
        tracks[WIN] = build(concat(tone(659, 659, 110, 0.22f, 0), tone(880, 880, 110, 0.22f, 0), tone(1109, 1109, 110, 0.22f, 0),
                tone(1319, 1319, 110, 0.22f, 0), tone(1760, 1760, 360, 0.2f, 0)));
        tracks[VROOM] = build(tone(90, 220, 600, 0.22f, 0.5f));
        tracks[WHOOSH] = build(tone(250, 1100, 300, 0.12f, 0.6f));
        tracks[SNAP] = build(concat(tone(1500, 1400, 30, 0.18f, 0.1f), tone(990, 990, 70, 0.14f, 0)));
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
