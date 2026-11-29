package com.jack.tvxiangqi;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件），音量都比较轻。 */
final class Sfx {
    static final int MOVE = 0, PICK = 1, PLACE = 2, CAPTURE = 3, CHECK = 4, WIN = 5, LOSE = 6, UNDO = 7, CLICK = 8, START = 9, BAD = 10, DRAW = 11;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[12];

    Sfx() {
        tracks[MOVE] = build(tone(760, 800, 18, 0.07f, 0));
        tracks[PICK] = build(tone(520, 680, 50, 0.16f, 0.2f));
        // 落子：木头“笃”的一声
        tracks[PLACE] = build(concat(tone(360, 260, 26, 0.34f, 0.75f), tone(210, 180, 70, 0.16f, 0.2f)));
        tracks[CAPTURE] = build(concat(tone(300, 220, 30, 0.34f, 0.8f), tone(660, 990, 70, 0.2f, 0), tone(990, 1320, 90, 0.18f, 0)));
        tracks[CHECK] = build(concat(tone(880, 880, 70, 0.22f, 0), tone(660, 660, 70, 0.22f, 0), tone(880, 880, 130, 0.22f, 0)));
        tracks[WIN] = build(concat(tone(523, 523, 110, 0.24f, 0), tone(587, 587, 110, 0.24f, 0), tone(698, 698, 110, 0.24f, 0), tone(880, 880, 110, 0.24f, 0), tone(1047, 1047, 420, 0.24f, 0)));
        tracks[LOSE] = build(concat(tone(698, 698, 160, 0.2f, 0), tone(587, 587, 160, 0.2f, 0), tone(698, 698, 340, 0.2f, 0)));
        tracks[UNDO] = build(tone(880, 440, 130, 0.16f, 0));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.18f, 0));
        tracks[START] = build(concat(tone(440, 440, 90, 0.24f, 0), tone(523, 523, 90, 0.24f, 0), tone(659, 659, 180, 0.24f, 0)));
        tracks[BAD] = build(tone(240, 200, 90, 0.16f, 0.4f));
        tracks[DRAW] = build(concat(tone(587, 587, 140, 0.22f, 0), tone(698, 698, 140, 0.22f, 0), tone(880, 880, 300, 0.22f, 0)));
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
