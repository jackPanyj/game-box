package com.jack.tvpoem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/**
 * 古诗填空的题库（纯 Java，不依赖 Android，方便单独自测）。
 * 每首：题目、朝代、作者、配图 emoji、诗句（每一句不带标点，两句一行，上句用“，”下句用“。”）。
 * 被云遮住的字只会选“整首诗里只出现一次”的字，这样接哪一朵云不会有歧义。
 */
final class PoemData {
    private PoemData() { }

    // 题目, 朝代, 作者, 图, 诗句...
    static final String[][] P = {
            // ---- 第 1 章：五言小诗 ----
            {"静夜思", "唐", "李白", "🌙", "床前明月光", "疑是地上霜", "举头望明月", "低头思故乡"},
            {"春晓", "唐", "孟浩然", "🐦", "春眠不觉晓", "处处闻啼鸟", "夜来风雨声", "花落知多少"},
            {"悯农", "唐", "李绅", "🌾", "锄禾日当午", "汗滴禾下土", "谁知盘中餐", "粒粒皆辛苦"},
            {"咏鹅", "唐", "骆宾王", "🦆", "鹅鹅鹅", "曲项向天歌", "白毛浮绿水", "红掌拨清波"},
            {"登鹳雀楼", "唐", "王之涣", "🏯", "白日依山尽", "黄河入海流", "欲穷千里目", "更上一层楼"},
            {"梅花", "宋", "王安石", "🌸", "墙角数枝梅", "凌寒独自开", "遥知不是雪", "为有暗香来"},
            {"鹿柴", "唐", "王维", "🌲", "空山不见人", "但闻人语响", "返景入深林", "复照青苔上"},
            {"池上", "唐", "白居易", "⛵", "小娃撑小艇", "偷采白莲回", "不解藏踪迹", "浮萍一道开"},
            // ---- 第 2 章：七言诗和数字诗 ----
            {"咏柳", "唐", "贺知章", "🍃", "碧玉妆成一树高", "万条垂下绿丝绦", "不知细叶谁裁出", "二月春风似剪刀"},
            {"画鸡", "明", "唐寅", "🐔", "头上红冠不用裁", "满身雪白走将来", "平生不敢轻言语", "一叫千门万户开"},
            {"村居", "清", "高鼎", "🎏", "草长莺飞二月天", "拂堤杨柳醉春烟", "儿童散学归来早", "忙趁东风放纸鸢"},
            {"小池", "宋", "杨万里", "🌊", "泉眼无声惜细流", "树阴照水爱晴柔", "小荷才露尖尖角", "早有蜻蜓立上头"},
            {"赠汪伦", "唐", "李白", "🚣", "李白乘舟将欲行", "忽闻岸上踏歌声", "桃花潭水深千尺", "不及汪伦送我情"},
            {"望庐山瀑布", "唐", "李白", "🌄", "日照香炉生紫烟", "遥看瀑布挂前川", "飞流直下三千尺", "疑是银河落九天"},
            {"绝句", "唐", "杜甫", "🕊", "两个黄鹂鸣翠柳", "一行白鹭上青天", "窗含西岭千秋雪", "门泊东吴万里船"},
            {"山村咏怀", "宋", "邵雍", "🏡", "一去二三里", "烟村四五家", "亭台六七座", "八九十枝花"},
            // ---- 第 3 章：诗人挑战（再加 4 首）----
            {"江雪", "唐", "柳宗元", "❄️", "千山鸟飞绝", "万径人踪灭", "孤舟蓑笠翁", "独钓寒江雪"},
            {"寻隐者不遇", "唐", "贾岛", "⛰", "松下问童子", "言师采药去", "只在此山中", "云深不知处"},
            {"古朗月行（节选）", "唐", "李白", "🌕", "小时不识月", "呼作白玉盘", "又疑瑶台镜", "飞在青云端"},
            {"春夜喜雨", "唐", "杜甫", "🌧", "好雨知时节", "当春乃发生", "随风潜入夜", "润物细无声", "野径云俱黑", "江船火独明", "晓看红湿处", "花重锦官城"},
    };

    static final int LEVELS = 3;
    static final int BABY_LEVELS = 2;

    /** 这一关能出的诗（下标）。第 3 关是全部。 */
    static ArrayList<Integer> pool(int level) {
        ArrayList<Integer> out = new ArrayList<>();
        for (int i = 0; i < P.length; i++) {
            if (level == 0 && i < 8) out.add(i);
            else if (level == 1 && i >= 8 && i < 16) out.add(i);
            else if (level >= 2) out.add(i);
        }
        return out;
    }

    static int lineCount(int poem) { return P[poem].length - 4; }

    static String line(int poem, int i) { return P[poem][4 + i]; }

    /** 这一关每首诗遮几个字（八句的长诗多遮两个）。 */
    static int blankCount(int level, int poem, boolean baby) {
        int base = baby ? (level == 0 ? 1 : 2) : (level == 0 ? 2 : level == 1 ? 3 : 4);
        return base + (lineCount(poem) > 4 ? 2 : 0);
    }

    /** 整首诗里只出现一次的字，才能被遮住。 */
    static boolean unique(int poem, char ch) {
        int n = 0;
        for (int i = 0; i < lineCount(poem); i++) {
            String l = line(poem, i);
            for (int k = 0; k < l.length(); k++) if (l.charAt(k) == ch) n++;
        }
        return n == 1;
    }

    /** 选 n 个要遮住的字：尽量分散在不同的句子里，每个位置是 {句序号, 第几个字}。不够选时返回的比 n 少。 */
    static ArrayList<int[]> blanks(int poem, int n, Random r) {
        ArrayList<int[]> out = new ArrayList<>();
        int lines = lineCount(poem);
        ArrayList<Integer> order = new ArrayList<>();
        for (int i = 0; i < lines; i++) if (line(poem, i).length() >= 5) order.add(i);
        Collections.shuffle(order, r);
        int round = 0;
        while (out.size() < n && round < 4) {
            for (int li : order) {
                if (out.size() >= n) break;
                String l = line(poem, li);
                ArrayList<Integer> cols = new ArrayList<>();
                for (int k = 0; k < l.length(); k++) {
                    if (!unique(poem, l.charAt(k))) continue;
                    boolean taken = false;
                    for (int[] b : out) if (b[0] == li && Math.abs(b[1] - k) <= 1) taken = true;
                    if (!taken) cols.add(k);
                }
                if (!cols.isEmpty()) out.add(new int[]{li, cols.get(r.nextInt(cols.size()))});
            }
            round++;
        }
        return out;
    }

    /** 所有诗里出现过的字（去重），用来做干扰的云。 */
    static String allChars() {
        StringBuilder sb = new StringBuilder();
        for (String[] p : P) {
            for (int i = 4; i < p.length; i++) {
                for (char ch : p[i].toCharArray()) if (sb.indexOf(String.valueOf(ch)) < 0) sb.append(ch);
            }
        }
        return sb.toString();
    }

    static boolean inPoem(int poem, char ch) {
        for (int i = 0; i < lineCount(poem); i++) if (line(poem, i).indexOf(ch) >= 0) return true;
        return false;
    }
}
