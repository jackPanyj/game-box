package com.jack.tvpiano;

import java.util.ArrayList;

/**
 * 儿歌曲谱（都是公有领域的传统 / 古典旋律，全部写成 C 大调，只用白键）。
 * 写法：音名 + 八度（C4 = 中央 do），冒号后面是拍数（不写就是 1 拍，".5" 是半拍），"|" 只是小节线，方便核对。
 * 琴键范围 C4~C6，超出范围的音在类加载时直接报错，避免谱子写错没发现。
 */
final class Songs {
    static final String[] NAMES = {"小星星", "玛丽有只小羊羔", "小蜜蜂", "两只老虎", "欢乐颂"};
    static final String[] ICONS = {"⭐", "🐑", "🐝", "🐯", "🎉"};
    static final int[] LEVEL = {1, 1, 2, 2, 3};          // 难度星星
    static final int[] BPM = {100, 108, 112, 112, 104};  // 听一听时的速度（每分钟拍数）

    private static final String[] SCORES = {
            // 小星星（法国民歌 Ah! vous dirai-je, maman）：1 1 5 5 6 6 5 - | 4 4 3 3 2 2 1 - ...
            "C4 C4 G4 G4 | A4 A4 G4:2 | F4 F4 E4 E4 | D4 D4 C4:2 |"
                    + " G4 G4 F4 F4 | E4 E4 D4:2 | G4 G4 F4 F4 | E4 E4 D4:2 |"
                    + " C4 C4 G4 G4 | A4 A4 G4:2 | F4 F4 E4 E4 | D4 D4 C4:2",
            // 玛丽有只小羊羔（美国儿歌，1830 年代）：3 2 1 2 | 3 3 3 - | 2 2 2 - | 3 5 5 - ...
            "E4 D4 C4 D4 | E4 E4 E4:2 | D4 D4 D4:2 | E4 G4 G4:2 |"
                    + " E4 D4 C4 D4 | E4 E4 E4 E4 | D4 D4 E4 D4 | C4:4",
            // 小蜜蜂（德国民歌 Hänschen klein 的曲调）：5 3 3 - | 4 2 2 - | 1 2 3 4 | 5 5 5 - ...
            "G4 E4 E4:2 | F4 D4 D4:2 | C4 D4 E4 F4 | G4 G4 G4:2 |"
                    + " G4 E4 E4:2 | F4 D4 D4:2 | C4 E4 G4 G4 | E4:4 |"
                    + " D4 D4 D4 D4 | D4 E4 F4:2 | E4 E4 E4 E4 | E4 F4 G4:2 |"
                    + " G4 E4 E4:2 | F4 D4 D4:2 | C4 E4 G4 G4 | C4:4",
            // 两只老虎（法国民歌 Frère Jacques），放在高一个八度，结尾的低音 sol 才弹得到
            // 1 2 3 1 | 1 2 3 1 | 3 4 5 - | 3 4 5 - | 56 54 3 1 | 56 54 3 1 | 1 5̣ 1 - | 1 5̣ 1 -
            "C5 D5 E5 C5 | C5 D5 E5 C5 | E5 F5 G5:2 | E5 F5 G5:2 |"
                    + " G5:.5 A5:.5 G5:.5 F5:.5 E5 C5 | G5:.5 A5:.5 G5:.5 F5:.5 E5 C5 |"
                    + " C5 G4 C5:2 | C5 G4 C5:2",
            // 欢乐颂（贝多芬第九交响曲，1824），同样放在高一个八度
            // 3 3 4 5 | 5 4 3 2 | 1 1 2 3 | 3. 2 2 - | 3 3 4 5 | 5 4 3 2 | 1 1 2 3 | 2. 1 1 - |
            // 2 2 3 1 | 2 34 3 1 | 2 34 3 2 | 1 2 5̣ - | 3 3 4 5 | 5 4 3 2 | 1 1 2 3 | 2. 1 1 -
            "E5 E5 F5 G5 | G5 F5 E5 D5 | C5 C5 D5 E5 | E5:1.5 D5:.5 D5:2 |"
                    + " E5 E5 F5 G5 | G5 F5 E5 D5 | C5 C5 D5 E5 | D5:1.5 C5:.5 C5:2 |"
                    + " D5 D5 E5 C5 | D5 E5:.5 F5:.5 E5 C5 | D5 E5:.5 F5:.5 E5 D5 | C5 D5 G4:2 |"
                    + " E5 E5 F5 G5 | G5 F5 E5 D5 | C5 C5 D5 E5 | D5:1.5 C5:.5 C5:2",
    };

    /** 每个音相对 C4 的半音数（0~24）。 */
    static final int[][] NOTE;
    /** 每个音的拍数。 */
    static final float[][] BEAT;
    /** 每个音从第几拍开始。 */
    static final float[][] START;
    /** 整首歌一共多少拍。 */
    static final float[] TOTAL;

    static {
        int n = SCORES.length;
        NOTE = new int[n][];
        BEAT = new float[n][];
        START = new float[n][];
        TOTAL = new float[n];
        for (int s = 0; s < n; s++) {
            ArrayList<String> toks = new ArrayList<>();
            for (String t : SCORES[s].trim().split("\\s+")) if (!t.equals("|")) toks.add(t);
            int m = toks.size();
            NOTE[s] = new int[m];
            BEAT[s] = new float[m];
            START[s] = new float[m];
            float at = 0;
            for (int i = 0; i < m; i++) {
                String t = toks.get(i);
                int colon = t.indexOf(':');
                NOTE[s][i] = pitch(colon < 0 ? t : t.substring(0, colon));
                BEAT[s][i] = colon < 0 ? 1f : Float.parseFloat(t.substring(colon + 1));
                START[s][i] = at;
                at += BEAT[s][i];
            }
            TOTAL[s] = at;
        }
    }

    static int count() { return NAMES.length; }

    /** "C4" → 0，"G4" → 7，"C6" → 24，"F#4" → 6。 */
    private static int pitch(String name) {
        int off = "C D EF G A B".indexOf(name.charAt(0));
        if (off < 0) throw new IllegalArgumentException("音名写错了：" + name);
        int pos = 1;
        if (name.charAt(pos) == '#') { off++; pos++; }
        int semi = 12 * (name.charAt(pos) - '4') + off;
        if (semi < 0 || semi > 24) throw new IllegalArgumentException("超出琴键范围：" + name);
        return semi;
    }

    private Songs() {}
}
