package com.jack.tvsnow;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都调得比较轻。 */
final class Sfx {
    static final int THROW = 0, HIT = 1, FREEZE = 2, KICK = 3, BOUNCE = 4, BREAK = 5, GEM = 6, ITEM = 7, JUMP = 8, HURT = 9,
            START = 10, CLEAR = 11, OVER = 12, CLICK = 13, MOVE = 14, BOSS_HIT = 15, BOSS_DOWN = 16, CLOUD = 17, FREE = 18, JOIN = 19,
            CHAIN = 20;   // CHAIN..CHAIN+4：连滚音阶越来越高
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[25];

    Sfx() {
        tracks[THROW] = build(tone(900, 500, 70, 0.12f, 0.5f));
        tracks[HIT] = build(concat(tone(700, 1000, 40, 0.16f, 0.3f), tone(1200, 1200, 40, 0.1f, 0)));
        tracks[FREEZE] = build(concat(tone(1568, 1568, 50, 0.18f, 0), tone(2093, 2093, 50, 0.18f, 0), tone(2637, 2637, 120, 0.16f, 0)));
        tracks[KICK] = build(concat(tone(220, 120, 60, 0.3f, 0.4f), tone(500, 700, 60, 0.14f, 0)));
        tracks[BOUNCE] = build(tone(300, 220, 70, 0.2f, 0.3f));
        tracks[BREAK] = build(concat(tone(1200, 600, 80, 0.2f, 0.7f), tone(1760, 1760, 60, 0.18f, 0), tone(2349, 2349, 140, 0.16f, 0)));
        tracks[GEM] = build(concat(tone(1760, 1760, 35, 0.13f, 0), tone(2637, 2637, 80, 0.12f, 0)));
        tracks[ITEM] = build(concat(tone(784, 784, 60, 0.2f, 0), tone(988, 988, 60, 0.2f, 0), tone(1319, 1319, 60, 0.2f, 0), tone(1568, 1568, 160, 0.2f, 0)));
        tracks[JUMP] = build(tone(420, 820, 100, 0.16f, 0));
        tracks[HURT] = build(concat(tone(600, 450, 120, 0.2f, 0.05f), tone(450, 350, 200, 0.18f, 0.05f)));
        tracks[START] = build(concat(tone(831, 831, 80, 0.22f, 0), tone(1047, 1047, 80, 0.22f, 0), tone(1245, 1245, 80, 0.22f, 0), tone(1661, 1661, 200, 0.22f, 0)));
        tracks[CLEAR] = build(concat(tone(1047, 1047, 90, 0.22f, 0), tone(1245, 1245, 90, 0.22f, 0), tone(1397, 1397, 90, 0.22f, 0), tone(1661, 1661, 90, 0.22f, 0),
                tone(1397, 1397, 90, 0.22f, 0), tone(2093, 2093, 360, 0.22f, 0)));
        tracks[OVER] = build(concat(tone(831, 831, 150, 0.2f, 0), tone(740, 740, 150, 0.2f, 0), tone(831, 831, 150, 0.2f, 0), tone(1047, 1047, 380, 0.2f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.16f, 0));
        tracks[MOVE] = build(tone(700, 780, 24, 0.1f, 0));
        tracks[BOSS_HIT] = build(concat(tone(260, 200, 60, 0.26f, 0.3f), tone(520, 520, 50, 0.14f, 0)));
        tracks[BOSS_DOWN] = build(concat(tone(523, 523, 90, 0.24f, 0), tone(659, 659, 90, 0.24f, 0), tone(784, 784, 90, 0.24f, 0),
                tone(1047, 1047, 90, 0.24f, 0), tone(1319, 1319, 90, 0.24f, 0), tone(1568, 1568, 420, 0.24f, 0)));
        tracks[CLOUD] = build(concat(tone(392, 370, 220, 0.14f, 0), tone(349, 330, 320, 0.14f, 0)));
        tracks[FREE] = build(tone(500, 900, 160, 0.16f, 0.4f));
        tracks[JOIN] = build(concat(tone(988, 988, 70, 0.2f, 0), tone(1319, 1319, 140, 0.2f, 0)));
        int[] chain = {523, 659, 784, 1047, 1319};
        for (int i = 0; i < 5; i++)
            tracks[CHAIN + i] = build(concat(tone(260, 160, 50, 0.24f, 0.5f), tone(chain[i], chain[i], 70, 0.2f, 0), tone(chain[i] * 1.5, chain[i] * 1.5, 120, 0.18f, 0)));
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
