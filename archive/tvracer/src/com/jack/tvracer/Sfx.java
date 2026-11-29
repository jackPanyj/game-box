package com.jack.tvracer;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）：倒计时、加速、漂移、道具、碰撞、冲线。音量都偏轻，没有一直响的引擎声。 */
final class Sfx {
    static final int CLICK = 0, REV = 1, COUNT = 2, GO = 3, SKID = 4, TURBO = 5, BUMP = 6, FINAL = 7, LAP = 8, FINISH = 9,
            BUBBLEPOP = 10, SPIN = 11, BOOST = 12, ITEM = 13, SPLAT = 14, BUBBLE = 15, STAR = 16, DROP = 17, PODIUM = 18, CHEER = 19;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[20];

    Sfx() {
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f, 0));
        tracks[REV] = build(tone(160, 320, 220, 0.18f, 0.35f));
        tracks[COUNT] = build(tone(660, 660, 160, 0.25f, 0));
        tracks[GO] = build(tone(1320, 1320, 420, 0.25f, 0));
        tracks[SKID] = build(tone(900, 700, 180, 0.08f, 0.9f));
        tracks[TURBO] = build(concat(tone(400, 900, 120, 0.22f, 0.3f), tone(900, 1100, 120, 0.16f, 0.2f)));
        tracks[BUMP] = build(tone(200, 140, 90, 0.25f, 0.5f));
        tracks[FINAL] = build(concat(tone(784, 784, 90, 0.25f, 0), tone(784, 784, 90, 0.25f, 0), tone(1047, 1047, 220, 0.25f, 0)));
        tracks[LAP] = build(concat(tone(880, 880, 80, 0.22f, 0), tone(1175, 1175, 140, 0.22f, 0)));
        tracks[FINISH] = build(concat(tone(1047, 1047, 90, 0.27f, 0), tone(1319, 1319, 90, 0.27f, 0), tone(1568, 1568, 90, 0.27f, 0), tone(2093, 2093, 380, 0.27f, 0)));
        tracks[BUBBLEPOP] = build(tone(1100, 350, 110, 0.22f, 0.3f));
        tracks[SPIN] = build(concat(tone(700, 300, 160, 0.2f, 0), tone(500, 250, 200, 0.16f, 0)));
        tracks[BOOST] = build(tone(300, 1200, 260, 0.2f, 0.25f));
        tracks[ITEM] = build(concat(tone(1200, 1200, 40, 0.15f, 0), tone(1500, 1500, 40, 0.15f, 0), tone(1800, 1800, 60, 0.15f, 0)));
        tracks[SPLAT] = build(tone(260, 90, 200, 0.24f, 0.7f));
        tracks[BUBBLE] = build(concat(tone(500, 900, 90, 0.2f, 0), tone(900, 1300, 110, 0.18f, 0)));
        tracks[STAR] = build(concat(tone(1047, 1047, 60, 0.2f, 0), tone(1319, 1319, 60, 0.2f, 0), tone(1568, 1568, 60, 0.2f, 0), tone(2093, 2093, 60, 0.2f, 0), tone(2637, 2637, 140, 0.2f, 0)));
        tracks[DROP] = build(tone(500, 200, 140, 0.2f, 0.4f));
        tracks[PODIUM] = build(concat(tone(784, 784, 110, 0.27f, 0), tone(1047, 1047, 110, 0.27f, 0), tone(1319, 1319, 110, 0.27f, 0), tone(1568, 1568, 110, 0.27f, 0), tone(2093, 2093, 450, 0.27f, 0)));
        tracks[CHEER] = build(concat(tone(659, 659, 110, 0.26f, 0), tone(784, 784, 110, 0.26f, 0), tone(988, 988, 110, 0.26f, 0), tone(1319, 1319, 360, 0.26f, 0)));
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
