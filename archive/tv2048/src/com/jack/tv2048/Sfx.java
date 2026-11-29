package com.jack.tv2048;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** 代码合成的音效。合并时数字越大，音越高（沿五声音阶往上爬）。 */
final class Sfx {
    static final int MOVE = 0, WIN = 1, OVER = 2, CLICK = 3, UNDO = 4, START = 5;
    private static final int RATE = 22050;

    private final AudioTrack[] tracks = new AudioTrack[6];
    private final AudioTrack[] merges = new AudioTrack[12];   // 4, 8, 16 … 8192

    Sfx() {
        tracks[MOVE] = build(tone(260, 200, 40, 0.18f));
        tracks[WIN] = build(concat(tone(523, 523, 120, 0.3f), tone(659, 659, 120, 0.3f), tone(784, 784, 120, 0.3f),
                tone(1047, 1047, 120, 0.3f), tone(784, 784, 120, 0.3f), tone(1047, 1047, 380, 0.3f)));
        tracks[OVER] = build(concat(tone(392, 392, 200, 0.3f), tone(311, 311, 200, 0.3f), tone(262, 220, 450, 0.3f)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f));
        tracks[UNDO] = build(tone(700, 420, 90, 0.25f));
        tracks[START] = build(concat(tone(523, 523, 80, 0.3f), tone(784, 784, 160, 0.3f)));
        // C 大调五声音阶：C D E G A，逐级往上
        int[] pent = {0, 2, 4, 7, 9};
        for (int k = 0; k < merges.length; k++) {
            int semis = 12 * (k / 5) + pent[k % 5];
            double f = 392 * Math.pow(2, semis / 12.0);
            merges[k] = build(concat(tone(f, f, 55, 0.28f), tone(f * 1.5, f * 1.5, 45, 0.18f)));
        }
    }

    void play(int id) { replay(tracks[id]); }

    /** value = 合并后的数字（4、8、16 …）。 */
    void merge(int value) {
        int k = 0;
        for (int v = value; v > 4; v >>= 1) k++;
        replay(merges[Math.min(k, merges.length - 1)]);
    }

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
        for (AudioTrack t : merges) if (t != null) t.release();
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
