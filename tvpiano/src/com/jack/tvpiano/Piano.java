package com.jack.tvpiano;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.Arrays;
import java.util.Random;

/**
 * 代码合成的钢琴音色（不带音频文件）。
 * 启动时在后台线程把 C4~C6 共 25 个音各合成 1.2 秒（几个泛音 + 指数衰减 + 很短的起音），
 * 然后用一小组 MODE_STATIC 声道轮流发声：每次挑"最早开始响"的那个声道，把这个音的数据拷进去再播。
 * 这样同时能叠好几个音，连续快弹也不会把前一个音硬生生掐断。
 * 内存：25 个音 × 52KB ≈ 1.3MB（Java 堆）+ 10 个声道 × 52KB（共享内存），32 位电视也吃得消。
 */
final class Piano {
    static final int NOTES = 25;
    private static final int RATE = 22050, VOICES = 10, LEN = RATE * 6 / 5, TABLE = 4096;

    private short[][] pcm;
    private AudioTrack[] voices;
    private final long[] started = new long[VOICES];
    private volatile boolean ready;
    private boolean released;

    Piano() {
        Thread th = new Thread(new Runnable() {
            @Override
            public void run() { prepare(); }
        }, "piano-render");
        th.setPriority(Thread.NORM_PRIORITY - 1);
        th.start();
    }

    boolean isReady() { return ready; }

    /** 播放第 semi 个音（0 = C4 … 24 = C6），vol 0~1。 */
    synchronized void play(int semi, float vol) {
        if (!ready || released || semi < 0 || semi >= NOTES) return;
        int pick = -1;
        long oldest = Long.MAX_VALUE;
        for (int i = 0; i < VOICES; i++) {   // 挑最早开始响的声道（它的余音最弱，被抢了也听不出来）
            if (voices[i] != null && started[i] < oldest) { oldest = started[i]; pick = i; }
        }
        if (pick < 0) return;
        AudioTrack t = voices[pick];
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.pause();
            t.stop();
            t.write(pcm[semi], 0, pcm[semi].length);   // 静态声道：直接覆盖缓冲区
            t.reloadStaticData();
            t.setVolume(vol);
            t.play();
            started[pick] = System.nanoTime();
        } catch (IllegalStateException ignored) {
        }
    }

    /** 离开界面时把还在响的音都停掉。 */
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
        float[] table = new float[TABLE];
        for (int i = 0; i < TABLE; i++) table[i] = (float) Math.sin(2 * Math.PI * i / TABLE);
        float[] buf = new float[LEN];
        short[][] out = new short[NOTES][];
        for (int n = 0; n < NOTES; n++) {
            synchronized (this) { if (released) return; }
            out[n] = render(n, buf, table);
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

    private static short[] render(int semi, float[] buf, float[] table) {
        Arrays.fill(buf, 0f);
        double f = 261.6256 * Math.pow(2, semi / 12.0);
        double d0 = 1.4 + f / 420.0;   // 高音衰减得快一些
        for (int k = 1; k <= 10; k++) {
            double fk = k * f * Math.sqrt(1 + 0.0004 * k * k);   // 琴弦的泛音会稍微偏高一点
            if (fk > 7500) break;
            double amp = Math.pow(k, -1.3) * Math.exp(-(k - 1) * f / 1500.0);   // 高音更纯净
            double dk = d0 * (1 + 0.5 * (k - 1));                               // 越高的泛音消失得越快
            partial(buf, table, fk, amp, dk, k * 0.37);
            if (k <= 3) partial(buf, table, fk * 1.0011, amp * 0.35, dk * 1.15, k * 1.3);   // 同音的第二根弦，略微走音，声音更暖
        }
        // 琴槌敲弦的一点"嗒"声：低通噪声，几毫秒就衰减掉
        Random rnd = new Random(semi * 7919L + 17);
        double lp = 0, ne = 0.18, nm = Math.exp(-1.0 / (RATE * 0.004));
        for (int i = 0; i < RATE / 40; i++) {
            lp += (rnd.nextDouble() * 2 - 1 - lp) * 0.25;
            buf[i] += (float) (lp * ne);
            ne *= nm;
        }
        // 整体包络：3 毫秒淡入；开头的"叮"稍快回落成"嗡"；最后 80 毫秒淡出，结尾不爆音
        int att = RATE * 3 / 1000, rel = RATE * 8 / 100;
        double bloom = 1, bm = Math.exp(-7.0 / RATE), peak = 1e-6;
        for (int i = 0; i < LEN; i++) {
            double g = 0.58 + 0.42 * bloom;
            bloom *= bm;
            if (i < att) g *= i / (double) att;
            int left = LEN - 1 - i;
            if (left < rel) g *= 0.5 - 0.5 * Math.cos(Math.PI * left / rel);
            buf[i] *= (float) g;
            peak = Math.max(peak, Math.abs(buf[i]));
        }
        // 统一音量（高音听起来更响，稍微压低一点）；峰值只到满幅的三分之一左右，叠几个音也不破
        double scale = 0.34 * (1 - 0.22 * semi / 24.0) / peak * Short.MAX_VALUE;
        short[] out = new short[LEN];
        for (int i = 0; i < LEN; i++) {
            double v = buf[i] * scale;
            out[i] = (short) Math.max(-32767, Math.min(32767, Math.round(v)));
        }
        return out;
    }

    /** 叠加一个按指数衰减的正弦泛音（查表，32 位电视上也很快）。 */
    private static void partial(float[] buf, float[] table, double freq, double amp, double decay, double phase0) {
        double ph = phase0 - Math.floor(phase0), inc = freq / RATE, env = amp, mul = Math.exp(-decay / RATE);
        for (int i = 0; i < LEN; i++) {
            buf[i] += (float) (table[(int) (ph * TABLE) & (TABLE - 1)] * env);
            ph += inc;
            if (ph >= 1) ph -= 1;
            env *= mul;
            if (env < 1e-5) break;
        }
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
