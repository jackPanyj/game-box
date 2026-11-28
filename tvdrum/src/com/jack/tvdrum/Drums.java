package com.jack.tvdrum;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.Arrays;
import java.util.Random;

/**
 * 代码合成的鼓声（不带音频文件）：噪声 + 音高包络。
 * 启动时在后台线程把每种鼓各合成一段（统一补齐到 0.9 秒），再用一组 MODE_STATIC 声道轮流发声，
 * 每次挑最早开始响的声道，所以连续快打也能叠在一起，不会把前一声硬掐断。
 * 另外合成了伴奏用的沙锤和 4 个低音。
 */
final class Drums {
    static final int KICK = 0, SNARE = 1, HAT = 2, TOM = 3, TOM_LO = 4, CRASH = 5, COWBELL = 6, CLAP = 7;
    static final int SHAKER = 8, BASS = 9;   // BASS..BASS+3：D2、G2、A2、C3
    static final int COUNT = 13;
    private static final int RATE = 22050, VOICES = 12, LEN = RATE * 9 / 10;

    private short[][] pcm;
    private AudioTrack[] voices;
    private final long[] started = new long[VOICES];
    private volatile boolean ready;
    private boolean released;

    Drums() {
        Thread th = new Thread(new Runnable() {
            @Override public void run() { prepare(); }
        }, "drum-render");
        th.setPriority(Thread.NORM_PRIORITY - 1);
        th.start();
    }

    boolean isReady() { return ready; }

    synchronized void play(int id, float vol) {
        if (!ready || released || id < 0 || id >= COUNT) return;
        int pick = -1;
        long oldest = Long.MAX_VALUE;
        for (int i = 0; i < VOICES; i++) {
            if (voices[i] != null && started[i] < oldest) { oldest = started[i]; pick = i; }
        }
        if (pick < 0) return;
        AudioTrack t = voices[pick];
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.write(pcm[id], 0, pcm[id].length);
            t.reloadStaticData();
            t.setVolume(Math.max(0f, Math.min(1f, vol)));
            t.play();
            started[pick] = System.nanoTime();
        } catch (IllegalStateException ignored) {
        }
    }

    synchronized void stopAll() {
        if (voices == null) return;
        for (int i = 0; i < VOICES; i++) {
            AudioTrack t = voices[i];
            if (t == null) continue;
            try {
                if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
                t.stop();
            } catch (IllegalStateException ignored) {
            }
            started[i] = 0;
        }
    }

    synchronized void release() {
        released = true;
        ready = false;
        if (voices != null) for (AudioTrack t : voices) if (t != null) t.release();
        voices = null;
        pcm = null;
    }

    // ------------------------------------------------------------ 合成

    private void prepare() {
        float[] buf = new float[LEN];
        short[][] out = new short[COUNT][];
        for (int id = 0; id < COUNT; id++) {
            synchronized (this) { if (released) return; }
            Arrays.fill(buf, 0f);
            float peak = render(id, buf);
            out[id] = finish(buf, peak);
        }
        AudioTrack[] vs = new AudioTrack[VOICES];
        for (int i = 0; i < VOICES; i++) vs[i] = build(out[0]);
        synchronized (this) {
            if (released) {
                for (AudioTrack t : vs) if (t != null) t.release();
                return;
            }
            pcm = out;
            voices = vs;
            ready = true;
        }
    }

    /** 往 buf 里合成一种声音，返回目标峰值（0~1）。 */
    private static float render(int id, float[] b) {
        Random rnd = new Random(1234 + id * 77L);
        double ph = 0, prev = 0, lp = 0, hp1 = 0, hp2 = 0;
        switch (id) {
            case KICK: {   // 音高从 160Hz 快速掉到 45Hz 的正弦 + 一下"哒"
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    double f = 45 + 115 * Math.exp(-t * 28);
                    ph += 2 * Math.PI * f / RATE;
                    double s = Math.sin(ph) * Math.exp(-t * 6.5);
                    s += (rnd.nextDouble() * 2 - 1) * 0.35 * Math.exp(-t * 420);
                    b[i] = (float) s;
                }
                return 0.55f;
            }
            case SNARE: {   // 鼓皮的两个音 + 高通噪声（响弦）
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    double n = rnd.nextDouble() * 2 - 1;
                    double h = n - prev; prev = n;
                    lp += (h - lp) * 0.6;
                    double s = Math.sin(2 * Math.PI * (180 + 40 * Math.exp(-t * 40)) * t) * 0.55 * Math.exp(-t * 22)
                            + Math.sin(2 * Math.PI * 330 * t) * 0.25 * Math.exp(-t * 28)
                            + lp * 0.75 * Math.exp(-t * 15);
                    b[i] = (float) s;
                }
                return 0.42f;
            }
            case HAT: case CRASH: {   // 金属感：几个不成谐波的方波 + 高通噪声
                double[] fr = {317, 421, 543, 659, 811, 1003};
                double[] p = new double[6];
                double dec = id == HAT ? 42 : 3.4;
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    double m = 0;
                    for (int k = 0; k < 6; k++) {
                        p[k] += fr[k] * (id == HAT ? 1.6 : 1.0) / RATE;
                        m += (p[k] - Math.floor(p[k])) < 0.5 ? 1 : -1;
                    }
                    double n = rnd.nextDouble() * 2 - 1;
                    double mix = m * 0.08 + n * 0.6;
                    double h1 = mix - hp1; hp1 = mix;   // 两次一阶差分 ≈ 高通
                    double h2 = h1 - hp2; hp2 = h1;
                    double att = Math.min(1, t / 0.0015);
                    double env = id == HAT ? Math.exp(-t * dec) : (0.65 * Math.exp(-t * dec) + 0.35 * Math.exp(-t * 14));
                    b[i] = (float) (h2 * att * env);
                }
                return id == HAT ? 0.24f : 0.27f;
            }
            case TOM: case TOM_LO: {
                double base = id == TOM ? 165 : 100, bend = id == TOM ? 75 : 50;
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    ph += 2 * Math.PI * (base + bend * Math.exp(-t * 14)) / RATE;
                    double s = Math.sin(ph) * Math.exp(-t * (id == TOM ? 7 : 5.5));
                    s += Math.sin(ph * 1.5) * 0.15 * Math.exp(-t * 18);
                    s += (rnd.nextDouble() * 2 - 1) * 0.25 * Math.exp(-t * 200);
                    b[i] = (float) s;
                }
                return 0.48f;
            }
            case COWBELL: {   // 两个方波 + 带通
                double p1 = 0, p2 = 0;
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    p1 += 562.0 / RATE; p2 += 845.0 / RATE;
                    double s = ((p1 - Math.floor(p1)) < 0.5 ? 1 : -1) + ((p2 - Math.floor(p2)) < 0.5 ? 1 : -1) * 0.8;
                    lp += (s - lp) * 0.35;
                    double h = lp - hp1; hp1 = lp;
                    double env = 0.6 * Math.exp(-t * 32) + 0.4 * Math.exp(-t * 9);
                    b[i] = (float) ((lp * 0.6 + h * 0.8) * env);
                }
                return 0.22f;
            }
            case CLAP: {   // 三下很短的噪声爆发 + 一段尾巴，带通在 1~2kHz
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    double n = rnd.nextDouble() * 2 - 1;
                    lp += (n - lp) * 0.45;
                    double h = lp - hp1; hp1 = lp;
                    double env = 0;
                    for (int k = 0; k < 3; k++) { double tk = t - k * 0.011; if (tk >= 0) env = Math.max(env, Math.exp(-tk * 320)); }
                    double tt = t - 0.033;
                    if (tt >= 0) env = Math.max(env, 0.75 * Math.exp(-tt * 17));
                    b[i] = (float) (h * env);
                }
                return 0.38f;
            }
            case SHAKER: {
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    double n = rnd.nextDouble() * 2 - 1;
                    double h = n - prev; prev = n;
                    double env = Math.min(1, t / 0.012) * Math.exp(-t * 38);
                    b[i] = (float) (h * env);
                }
                return 0.13f;
            }
            default: {   // 低音：柔和的拨弦感
                int[] midi = {38, 43, 45, 48};
                double f = 440 * Math.pow(2, (midi[id - BASS] - 69) / 12.0);
                for (int i = 0; i < LEN; i++) {
                    double t = i / (double) RATE;
                    ph += 2 * Math.PI * f / RATE;
                    double s = Math.sin(ph) + 0.35 * Math.sin(2 * ph) + 0.12 * Math.sin(3 * ph);
                    double env = Math.min(1, t / 0.006) * Math.exp(-t * 4.5);
                    b[i] = (float) (s * env);
                }
                return 0.32f;
            }
        }
    }

    private static short[] finish(float[] buf, float target) {
        double peak = 1e-6;
        int rel = RATE * 6 / 100;
        for (int i = 0; i < LEN; i++) {
            int left = LEN - 1 - i;
            if (left < rel) buf[i] *= (float) (0.5 - 0.5 * Math.cos(Math.PI * left / rel));   // 结尾淡出，不爆音
            peak = Math.max(peak, Math.abs(buf[i]));
        }
        double scale = target / peak * Short.MAX_VALUE;
        short[] out = new short[LEN];
        for (int i = 0; i < LEN; i++) out[i] = (short) Math.max(-32767, Math.min(32767, Math.round(buf[i] * scale)));
        return out;
    }

    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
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
