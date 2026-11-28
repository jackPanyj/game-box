package com.jack.tvsimon;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * 代码合成的音效（不带音频文件）。四个小动物各有自己的音高和音色：
 * ▲ 小鸡 G5 清亮带一点颤音，▶ 青蛙 E5 开头往上一滑，▼ 小猪 C5 圆圆的三角波，◀ 小鲸鱼 A4 柔和悠长。
 */
final class Sfx {
    static final int PAD = 0;   // PAD..PAD+3：四个小动物
    static final int YAY = 4, OOPS = 5, START = 6, CLICK = 7, MOVE = 8, END = 9, LISTEN = 10;
    private static final int RATE = 22050;
    private static final double[] PAD_F = {784, 659.25, 523.25, 440};
    private final AudioTrack[] tracks = new AudioTrack[11];

    Sfx() {
        for (int i = 0; i < 4; i++) tracks[PAD + i] = build(pad(i, 520));
        tracks[YAY] = build(concat(tone(1047, 1047, 80, 0.2f, 0), tone(1319, 1319, 80, 0.2f, 0), tone(1568, 1568, 80, 0.2f, 0), tone(2093, 2093, 260, 0.2f, 0)));
        tracks[OOPS] = build(concat(tone(520, 440, 160, 0.16f, 0), tone(440, 392, 260, 0.14f, 0)));   // 轻轻的“咦～”，不刺耳
        tracks[START] = build(concat(tone(554, 554, 90, 0.2f, 0), tone(698, 698, 90, 0.2f, 0), tone(831, 831, 90, 0.2f, 0), tone(1109, 1109, 220, 0.2f, 0)));
        tracks[CLICK] = build(tone(1400, 1400, 22, 0.15f, 0));
        tracks[MOVE] = build(tone(700, 780, 24, 0.1f, 0));
        tracks[END] = build(concat(tone(698, 698, 150, 0.18f, 0), tone(831, 831, 150, 0.18f, 0), tone(1047, 1047, 150, 0.18f, 0), tone(1397, 1397, 420, 0.18f, 0)));
        tracks[LISTEN] = build(concat(tone(988, 988, 50, 0.1f, 0), tone(1175, 1175, 90, 0.1f, 0)));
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

    /** 小动物的歌声：柔和起音、慢慢衰减，每只的音色不一样。 */
    private static short[] pad(int which, int ms) {
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        double phase = 0, f = PAD_F[which];
        int attack = RATE * 12 / 1000;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE, u = i / (double) n;
            double ff = f;
            if (which == 0) ff = f * (1 + 0.012 * Math.sin(2 * Math.PI * 6 * t));          // 小鸡：轻轻颤
            else if (which == 1) ff = f * (0.82 + 0.18 * Math.min(1, t / 0.05));            // 青蛙：开头往上一滑
            else if (which == 3) ff = f * (1 + 0.006 * Math.sin(2 * Math.PI * 4 * t));      // 小鲸鱼：慢慢晃
            phase += 2 * Math.PI * ff / RATE;
            double s;
            switch (which) {
                case 0: s = Math.sin(phase) + 0.35 * Math.sin(2 * phase) + 0.15 * Math.sin(3 * phase); s *= 0.7; break;
                case 1: s = Math.sin(phase) + 0.25 * Math.sin(3 * phase); s *= 0.8; break;
                case 2: s = (2 / Math.PI) * Math.asin(Math.sin(phase)) + 0.2 * Math.sin(2 * phase); s *= 0.85; break;
                default: s = Math.sin(phase) + 0.12 * Math.sin(2 * phase); break;
            }
            double env = (i < attack ? i / (double) attack : 1.0) * Math.exp(-(which == 3 ? 2.0 : 3.2) * u);
            if (u > 0.9) env *= (1 - u) / 0.1;   // 尾巴收干净，不咔哒
            out[i] = (short) (Math.max(-1, Math.min(1, s * env * 0.26)) * Short.MAX_VALUE);
        }
        return out;
    }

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
