package com.jack.tvblocks;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效。一次消掉的行数越多，音越高越热闹。 */
final class Sfx {
    static final int MOVE = 0, ROTATE = 1, LOCK = 2, LEVEL = 3, OVER = 4, START = 5, CLICK = 6;
    private static final int RATE = 22050;

    private final AudioTrack[] tracks = new AudioTrack[7];
    private final AudioTrack[] clears = new AudioTrack[4];   // 消 1~4 行

    Sfx() {
        tracks[MOVE] = build(tone(700, 700, 15, 0.12f));
        tracks[ROTATE] = build(tone(880, 1180, 40, 0.18f));
        tracks[LOCK] = build(tone(180, 120, 70, 0.35f));
        tracks[LEVEL] = build(concat(tone(659, 659, 90, 0.3f), tone(784, 784, 90, 0.3f), tone(988, 988, 90, 0.3f),
                tone(1319, 1319, 260, 0.3f)));
        tracks[OVER] = build(concat(tone(440, 440, 180, 0.3f), tone(392, 392, 180, 0.3f),
                tone(330, 330, 180, 0.3f), tone(262, 200, 450, 0.3f)));
        tracks[START] = build(concat(tone(523, 523, 80, 0.3f), tone(784, 784, 160, 0.3f)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f));
        double[][] chords = {{523}, {523, 659}, {523, 659, 784}, {523, 659, 784, 1047}};
        for (int n = 0; n < 4; n++) {
            short[][] parts = new short[chords[n].length][];
            for (int i = 0; i < parts.length; i++) parts[i] = tone(chords[n][i], chords[n][i] * 1.02, 80, 0.28f);
            clears[n] = build(concat(parts));
        }
    }

    void play(int id) { replay(tracks[id]); }

    void clear(int lines) { replay(clears[Math.max(1, Math.min(4, lines)) - 1]); }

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
        for (AudioTrack t : clears) if (t != null) t.release();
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
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.2 * t);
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
