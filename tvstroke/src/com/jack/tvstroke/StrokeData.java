package com.jack.tvstroke;

import java.util.ArrayList;

/**
 * 笔画笔顺的题库（纯 Java，不依赖 Android，方便单独自测）。
 * 每个字：汉字、拼音、配图 emoji、笔画名称（按笔顺）、每一笔的路径（100×100 的田字格坐标，写法像 SVG：M 起点，L 直线，Q 二次曲线）。
 * 笔画名称和笔顺按《现代汉语通用字笔顺规范》。
 */
final class StrokeData {
    private StrokeData() { }

    /** 汉字, 拼音, 图, 笔画名（按笔顺，空格分隔）, 路径（每一笔一条，用 | 分隔，顺序和笔画名一一对应） */
    static final String[][] E = {
            {"一", "yī", "1️⃣", "横",
                    "M12 52 L88 52"},
            {"二", "èr", "2️⃣", "横 横",
                    "M24 32 L76 32|M12 70 L88 70"},
            {"十", "shí", "🔟", "横 竖",
                    "M12 50 L88 50|M50 12 L50 90"},
            {"人", "rén", "👤", "撇 捺",
                    "M48 14 Q44 56 12 88|M44 42 Q62 66 90 88"},
            {"八", "bā", "8️⃣", "撇 捺",
                    "M42 24 Q36 60 14 86|M58 40 Q70 66 88 84"},
            {"又", "yòu", "🔁", "横撇 捺",
                    "M16 24 L78 24 Q66 54 20 84|M32 46 Q62 64 88 86"},
            {"力", "lì", "💪", "横折钩 撇",
                    "M16 38 L72 38 L72 82 Q72 92 60 90|M52 10 Q50 54 16 86"},
            {"三", "sān", "3️⃣", "横 横 横",
                    "M26 24 L74 24|M34 50 L66 50|M12 78 L88 78"},
            {"大", "dà", "🐘", "横 撇 捺",
                    "M12 40 L88 40|M52 14 Q46 62 14 90|M48 46 Q66 70 90 90"},
            {"小", "xiǎo", "🐜", "竖钩 撇 点",
                    "M50 14 L50 82 Q50 90 40 86|M32 40 Q28 58 14 68|M68 40 L82 62"},
            {"山", "shān", "⛰", "竖 竖折 竖",
                    "M50 14 L50 84|M14 44 L14 86 L86 86|M86 44 L86 86"},
            {"口", "kǒu", "👄", "竖 横折 横",
                    "M24 22 L24 80|M24 22 L76 22 L76 80|M24 80 L76 80"},
            {"上", "shàng", "⬆️", "竖 横 横",
                    "M40 14 L40 82|M40 46 L66 46|M12 84 L88 84"},
            {"下", "xià", "⬇️", "横 竖 点",
                    "M12 18 L88 18|M48 18 L48 90|M60 42 L74 60"},
            {"土", "tǔ", "🌱", "横 竖 横",
                    "M26 44 L74 44|M50 14 L50 80|M12 82 L88 82"},
            {"工", "gōng", "🔧", "横 竖 横",
                    "M20 20 L80 20|M50 20 L50 80|M12 82 L88 82"},
            {"子", "zǐ", "👶", "横撇 竖钩 横",
                    "M22 22 L68 22 Q62 36 36 48|M50 40 L50 86 Q50 94 38 90|M14 62 L86 62"},
            {"女", "nǚ", "👩", "撇点 撇 横",
                    "M56 14 Q40 34 20 54 L52 46|M64 28 Q54 62 14 90|M10 60 L90 60"},
            {"才", "cái", "🎓", "横 竖钩 撇",
                    "M14 44 L86 44|M50 14 L50 84 Q50 92 38 88|M50 34 Q40 54 18 66"},
            {"干", "gān", "🌵", "横 横 竖",
                    "M22 28 L78 28|M12 54 L88 54|M50 28 L50 90"},
            {"千", "qiān", "🔢", "撇 横 竖",
                    "M62 12 Q50 22 28 28|M12 52 L88 52|M52 20 L52 90"},
            {"个", "gè", "🍎", "撇 捺 竖",
                    "M48 14 Q38 32 12 48|M52 14 Q64 32 90 48|M50 34 L50 90"},
            {"日", "rì", "☀️", "竖 横折 横 横",
                    "M26 12 L26 88|M26 12 L74 12 L74 88|M26 50 L74 50|M26 88 L74 88"},
            {"月", "yuè", "🌙", "撇 横折钩 横 横",
                    "M36 12 Q34 60 18 88|M36 12 L74 12 L74 80 Q74 90 62 88|M36 38 L74 38|M36 62 L74 62"},
            {"水", "shuǐ", "💧", "竖钩 横撇 撇 捺",
                    "M50 12 L50 84 Q50 92 40 88|M16 42 L38 42 Q36 62 14 82|M64 30 Q58 56 42 72|M54 50 Q72 68 90 84"},
            {"火", "huǒ", "🔥", "点 撇 撇 捺",
                    "M28 38 L20 54|M74 28 Q70 46 58 54|M52 14 Q50 56 14 90|M50 48 Q66 70 90 90"},
            {"木", "mù", "🌳", "横 竖 撇 捺",
                    "M12 40 L88 40|M50 12 L50 90|M48 44 Q40 68 14 84|M52 44 Q62 68 90 84"},
            {"中", "zhōng", "🎯", "竖 横折 横 竖",
                    "M26 30 L26 70|M26 30 L74 30 L74 70|M26 70 L74 70|M50 8 L50 92"},
            {"王", "wáng", "👑", "横 横 竖 横",
                    "M22 18 L78 18|M30 48 L70 48|M50 18 L50 84|M12 84 L88 84"},
            {"手", "shǒu", "✋", "撇 横 横 竖钩",
                    "M70 14 Q40 20 20 30|M18 42 L82 42|M22 62 L78 62|M50 30 L50 86 Q50 94 36 90"},
            {"天", "tiān", "☁️", "横 横 撇 捺",
                    "M26 22 L74 22|M12 46 L88 46|M52 26 Q46 66 14 90|M48 54 Q66 74 90 90"},
            {"文", "wén", "📚", "点 横 撇 捺",
                    "M50 10 L52 24|M14 38 L86 38|M60 42 Q50 66 16 90|M34 44 Q60 66 88 90"},
            {"心", "xīn", "❤️", "点 卧钩 点 点",
                    "M26 44 L34 58|M46 38 Q48 72 62 76 Q76 78 82 62|M58 20 L66 36|M78 30 L88 44"},
            {"牛", "niú", "🐮", "撇 横 横 竖",
                    "M42 12 Q38 24 22 34|M20 38 L72 38|M10 62 L90 62|M54 14 L54 90"},
            {"开", "kāi", "🔓", "横 横 撇 竖",
                    "M16 30 L84 30|M8 56 L92 56|M40 30 Q38 60 16 86|M64 30 L64 90"},
            {"方", "fāng", "🧭", "点 横 横折钩 撇",
                    "M50 10 L52 24|M14 34 L86 34|M34 50 L76 50 L76 82 Q76 90 64 88|M44 50 Q40 76 16 90"},
            {"目", "mù", "👀", "竖 横折 横 横 横",
                    "M28 10 L28 90|M28 10 L72 10 L72 90|M28 37 L72 37|M28 63 L72 63|M28 90 L72 90"},
            {"田", "tián", "🌾", "竖 横折 横 竖 横",
                    "M16 16 L16 84|M16 16 L84 16 L84 84|M16 50 L84 50|M50 16 L50 84|M16 84 L84 84"},
            {"白", "bái", "⚪", "撇 竖 横折 横 横",
                    "M44 10 Q40 22 34 32|M26 32 L26 90|M26 32 L74 32 L74 90|M26 60 L74 60|M26 90 L74 90"},
            {"石", "shí", "🗿", "横 撇 竖 横折 横",
                    "M12 28 L88 28|M52 12 Q44 40 14 62|M30 46 L30 90|M30 46 L72 46 L72 90|M30 90 L72 90"},
            {"米", "mǐ", "🍚", "点 撇 横 竖 撇 捺",
                    "M32 24 L40 36|M70 18 Q66 30 54 38|M12 52 L88 52|M50 12 L50 90|M48 56 Q38 76 14 90|M52 56 Q62 76 88 90"},
    };

    static final String[] NAMES = {"横", "竖", "撇", "捺", "点", "横折", "竖钩", "横撇", "横折钩", "撇点", "卧钩", "竖折"};

    /** 难度分组：按笔画数。0=1~2笔，1=3笔，2=4笔，3=4笔以上，4=全部。 */
    static ArrayList<Integer> pool(int level) {
        ArrayList<Integer> out = new ArrayList<>();
        for (int i = 0; i < E.length; i++) {
            int n = strokeCount(i);
            boolean ok;
            switch (level) {
                case 0: ok = n <= 2; break;
                case 1: ok = n == 3; break;
                case 2: ok = n == 4; break;
                case 3: ok = n >= 4; break;
                default: ok = true; break;
            }
            if (ok) out.add(i);
        }
        return out;
    }

    static int strokeCount(int ch) { return E[ch][3].split(" ").length; }

    static String[] names(int ch) { return E[ch][3].split(" "); }

    static String[] paths(int ch) { return E[ch][4].split("\\|"); }

    /** 画笔的形状：0 普通，1 撇（由粗变细），2 捺（由细变粗），3 点。 */
    static int kind(String name) {
        if (name.equals("撇") || name.equals("撇点")) return 1;
        if (name.equals("捺")) return 2;
        if (name.equals("点")) return 3;
        return 0;
    }

    /** 把路径按固定间距取点，写进 xs / ys，返回点数（最后一个点一定是路径终点）。 */
    static int sample(String d, float step, float[] xs, float[] ys) {
        String[] t = d.replaceAll("([MLQ])", " $1 ").trim().split("\\s+");
        float[] lx = new float[64], ly = new float[64];
        int n = 0, i = 0;
        float cx = 0, cy = 0;
        while (i < t.length) {
            String cmd = t[i++];
            if (cmd.equals("M") || cmd.equals("L")) {
                cx = Float.parseFloat(t[i++]); cy = Float.parseFloat(t[i++]);
                lx[n] = cx; ly[n] = cy; n++;
            } else if (cmd.equals("Q")) {
                float qx = Float.parseFloat(t[i++]), qy = Float.parseFloat(t[i++]);
                float ex = Float.parseFloat(t[i++]), ey = Float.parseFloat(t[i++]);
                for (int k = 1; k <= 12; k++) {
                    float u = k / 12f, v = 1 - u;
                    lx[n] = v * v * cx + 2 * v * u * qx + u * u * ex;
                    ly[n] = v * v * cy + 2 * v * u * qy + u * u * ey;
                    n++;
                }
                cx = ex; cy = ey;
            } else {
                throw new IllegalArgumentException("bad path: " + d);
            }
        }
        // 沿折线均匀取点
        int cnt = 0;
        xs[cnt] = lx[0]; ys[cnt] = ly[0]; cnt++;
        float carry = 0;
        for (int k = 1; k < n; k++) {
            float dx = lx[k] - lx[k - 1], dy = ly[k] - ly[k - 1];
            float seg = (float) Math.sqrt(dx * dx + dy * dy);
            float pos = step - carry;
            while (pos <= seg) {
                float u = pos / seg;
                xs[cnt] = lx[k - 1] + dx * u; ys[cnt] = ly[k - 1] + dy * u; cnt++;
                pos += step;
            }
            carry = seg - (pos - step);
        }
        if (xs[cnt - 1] != lx[n - 1] || ys[cnt - 1] != ly[n - 1]) { xs[cnt] = lx[n - 1]; ys[cnt] = ly[n - 1]; cnt++; }
        return cnt;
    }
}
