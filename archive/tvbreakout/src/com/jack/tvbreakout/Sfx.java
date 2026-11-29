package com.jack.tvbreakout;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效（不带音频文件）。砖块按所在行发出不同音高。 */
final class Sfx {
    static final int PADDLE = 0, WALL = 1, LOSE = 2, POWER = 3, CLEAR = 4, OVER = 5, START = 6, CLICK = 7;
    static final int BRICK_ROWS = 7;
    private static final int RATE = 22050;

    private final AudioTrack[] tracks = new AudioTrack[8];
    private final AudioTrack[] bricks = new AudioTrack[BRICK_ROWS];
    private final AudioTrack metal;

    Sfx() {
        tracks[PADDLE] = build(tone(330, 440, 60, 0.35f));
        tracks[WALL] = build(tone(900, 900, 18, 0.15f));
        tracks[LOSE] = build(tone(392, 110, 450, 0.35f));
        tracks[POWER] = build(concat(tone(784, 784, 60, 0.25f), tone(988, 988, 60, 0.25f), tone(1319, 1319, 120, 0.25f)));
        tracks[CLEAR] = build(concat(tone(523, 523, 110, 0.3f), tone(659, 659, 110, 0.3f), tone(784, 784, 110, 0.3f),
                tone(1047, 1047, 110, 0.3f), tone(1319, 1319, 300, 0.3f)));
        tracks[OVER] = build(concat(tone(392, 392, 180, 0.3f), tone(330, 330, 180, 0.3f), tone(262, 200, 420, 0.3f)));
        tracks[START] = build(concat(tone(523, 523, 80, 0.3f), tone(784, 784, 160, 0.3f)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f));
        // 七行砖块：从上到下音越来越低（C 大调五声音阶）
        double[] notes = {1568, 1319, 1175, 988, 880, 784, 659};
        for (int i = 0; i < BRICK_ROWS; i++) bricks[i] = build(tone(notes[i], notes[i], 70, 0.28f));
        metal = build(tone(1800, 1600, 50, 0.22f));   // 硬砖块第一下：清脆的「叮」
    }

    void play(int id) { replay(tracks[id]); }

    void brick(int row) { replay(bricks[Math.max(0, Math.min(BRICK_ROWS - 1, row))]); }

    void metal() { replay(metal); }

    private static void replay(AudioTrack t) {
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
        }
    }

    void release() {
        for (AudioTrack t : tracks) if (t != null) t.release();
        for (AudioTrack t : bricks) if (t != null) t.release();
        if (metal != null) metal.release();
    }

    private static short[] tone(double f0, double f1, int ms, float vol) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0;
        int attack = Math.max(1, RATE * 3 / 1000);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            phase += 2 * Math.PI * (f0 + (f1 - f0) * t) / RATE;
            double s = Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.2;
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.5 * t);
            out[i] = (short) (s * env * vol * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] concat(short[]... parts) {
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
