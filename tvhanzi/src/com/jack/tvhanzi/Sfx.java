package com.jack.tvhanzi;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。 */
final class Sfx {
    static final int MOVE = 0, CLICK = 1, RIGHT = 2, SOFT = 3, POP = 4, STAR = 5, START = 6, WIN = 7, WHOOSH = 8,
            T1 = 9, T2 = 10, T3 = 11, T4 = 12, LOCK = 13, HOP = 14;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[15];

    Sfx() {
        tracks[MOVE] = build(tone(660, 720, 24, 0.08f, 0));
        tracks[CLICK] = build(tone(1200, 1200, 22, 0.16f, 0));
        // 答对：五声音阶往上跳的小铃声
        tracks[RIGHT] = build(concat(tone(784, 784, 70, 0.22f, 0), tone(988, 988, 70, 0.22f, 0), tone(1175, 1175, 160, 0.22f, 0)));
        // 没选对：软软的“嘟嘟”，不刺耳
        tracks[SOFT] = build(concat(tone(392, 370, 110, 0.16f, 0), tone(330, 320, 160, 0.14f, 0)));
        tracks[POP] = build(tone(900, 1500, 50, 0.18f, 0.25f));
        tracks[STAR] = build(concat(tone(1319, 1319, 50, 0.18f, 0), tone(1760, 1760, 110, 0.16f, 0)));
        tracks[START] = build(concat(tone(587, 587, 80, 0.24f, 0), tone(740, 740, 80, 0.24f, 0), tone(880, 880, 80, 0.24f, 0), tone(1175, 1175, 170, 0.24f, 0)));
        tracks[WIN] = build(concat(tone(880, 880, 110, 0.24f, 0), tone(988, 988, 110, 0.24f, 0), tone(1175, 1175, 110, 0.24f, 0),
                tone(1480, 1480, 110, 0.24f, 0), tone(1760, 1760, 360, 0.22f, 0)));
        tracks[WHOOSH] = build(tone(300, 1300, 260, 0.12f, 0.55f));
        // 四个声调：一声平、二声扬、三声拐弯、四声降
        tracks[T1] = build(tone(560, 560, 320, 0.2f, 0));
        tracks[T2] = build(tone(400, 640, 320, 0.2f, 0));
        tracks[T3] = build(concat(tone(470, 350, 180, 0.2f, 0), tone(350, 540, 180, 0.2f, 0)));
        tracks[T4] = build(tone(700, 360, 260, 0.2f, 0));
        tracks[LOCK] = build(concat(tone(300, 300, 60, 0.14f, 0.2f), tone(260, 260, 90, 0.12f, 0.2f)));
        tracks[HOP] = build(tone(500, 900, 110, 0.12f, 0));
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
