package com.jack.tvlane;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：跳、落地、滑铲、换道、金币、道具。音量都偏轻。 */
final class Sfx {
    static final int JUMP = 0, LAND = 1, SLIDE = 2, SWOOSH = 3, COIN = 4, COIN2 = 5, POWER = 6, POPSHIELD = 7, BUMP = 8, CRASH = 9, START = 10, OVER = 11, CLICK = 12;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[13];

    Sfx() {
        tracks[JUMP] = build(tone(380, 820, 130, 0.22f, 0));
        tracks[LAND] = build(tone(180, 120, 50, 0.16f, 0.6f));
        tracks[SLIDE] = build(tone(500, 260, 200, 0.12f, 0.85f));
        tracks[SWOOSH] = build(tone(700, 420, 80, 0.08f, 0.7f));
        tracks[COIN] = build(concat(tone(1319, 1319, 40, 0.16f, 0), tone(1976, 1976, 90, 0.16f, 0)));
        tracks[COIN2] = build(concat(tone(1480, 1480, 40, 0.16f, 0), tone(2217, 2217, 90, 0.16f, 0)));
        tracks[POWER] = build(concat(tone(659, 659, 60, 0.25f, 0), tone(880, 880, 60, 0.25f, 0), tone(1175, 1175, 60, 0.25f, 0), tone(1568, 1568, 160, 0.25f, 0)));
        tracks[POPSHIELD] = build(concat(tone(1200, 400, 90, 0.25f, 0.3f), tone(800, 900, 80, 0.15f, 0)));
        tracks[BUMP] = build(tone(240, 160, 140, 0.25f, 0.4f));
        tracks[CRASH] = build(concat(tone(300, 120, 220, 0.3f, 0.6f), tone(392, 330, 160, 0.2f, 0), tone(330, 262, 260, 0.2f, 0)));
        tracks[START] = build(concat(tone(659, 659, 80, 0.28f, 0), tone(784, 784, 80, 0.28f, 0), tone(988, 988, 80, 0.28f, 0), tone(1319, 1319, 200, 0.28f, 0)));
        tracks[OVER] = build(concat(tone(988, 988, 120, 0.26f, 0), tone(784, 784, 120, 0.26f, 0), tone(880, 880, 120, 0.26f, 0), tone(1175, 1175, 360, 0.26f, 0)));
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
