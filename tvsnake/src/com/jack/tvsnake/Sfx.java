package com.jack.tvsnake;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 用代码实时合成的游戏音效（不带任何音频文件，安装包保持很小）。
 * 启动时把每个音效合成成一小段 PCM，放进 AudioTrack 的静态缓冲区，播放时直接重放。
 */
final class Sfx {
    static final int EAT = 0, START = 1, OVER = 2, RECORD = 3, BUMP = 4, CLICK = 5;
    private static final int RATE = 22050;

    private final AudioTrack[] tracks = new AudioTrack[6];

    Sfx() {
        tracks[EAT] = build(concat(tone(660, 990, 70, 0.35f), tone(990, 1320, 50, 0.25f)));
        tracks[START] = build(concat(tone(523, 523, 90, 0.3f), tone(659, 659, 90, 0.3f), tone(784, 784, 160, 0.3f)));
        tracks[OVER] = build(tone(440, 140, 520, 0.35f));
        tracks[RECORD] = build(concat(tone(523, 523, 100, 0.3f), tone(659, 659, 100, 0.3f),
                tone(784, 784, 100, 0.3f), tone(1047, 1047, 260, 0.3f)));
        tracks[BUMP] = build(tone(200, 110, 90, 0.45f));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.2f));
    }

    void play(int id) {
        AudioTrack t = tracks[id];
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
            // 音频设备忙或已释放：这次就不响了
        }
    }

    void release() {
        for (int i = 0; i < tracks.length; i++) {
            if (tracks[i] != null) { tracks[i].release(); tracks[i] = null; }
        }
    }

    /** 从 f0 滑到 f1 的一段音：正弦 + 少量二次谐波，带快速起音和指数衰减。 */
    private static short[] tone(double f0, double f1, int ms, float vol) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0;
        int attack = Math.max(1, RATE * 4 / 1000);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            double f = f0 + (f1 - f0) * t;
            phase += 2 * Math.PI * f / RATE;
            double s = Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.2;
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-3.0 * t);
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
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    new AudioFormat.Builder()
                            .setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (Exception e) {
            return null;   // 拿不到音频资源时静音运行
        }
    }
}
