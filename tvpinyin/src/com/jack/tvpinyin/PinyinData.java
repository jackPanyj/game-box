package com.jack.tvpinyin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/**
 * 拼音拼读的题库和出题逻辑（纯 Java，不依赖 Android，方便单独自测）。
 * 每一条：声母、韵母、带声调的音节、代表的汉字、词、配图 emoji。
 * 是否能拼成音节，查 VALID 表（按声母列出能拼的全部韵母），干扰项只会从“拼不成”的韵母（或声母）里挑。
 */
final class PinyinData {
    private PinyinData() { }

    static final String[] INITIALS = {"b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "j", "q", "x", "z", "c", "s"};

    /** 声母 -> 能拼的全部韵母（含少见的拼法，宁多勿少，这样干扰项一定拼不成）。j q x 后面的 ü 写作 u，两种都算能拼。 */
    private static final String[][] VALID = {
            {"b", "a o ai ei ao an en ang eng i ie iao ian in ing u"},
            {"p", "a o ai ei ao ou an en ang eng i ie iao ian in ing u"},
            {"m", "a o e ai ei ao ou an en ang eng i ie iao iu ian in ing u"},
            {"f", "a o ei ou an en ang eng u"},
            {"d", "a e ai ei ao ou an en ang eng ong i ie iao iu ian ing u uo ui uan un"},
            {"t", "a e ai ei ao ou an ang eng ong i ie iao ian ing u uo ui uan un"},
            {"n", "a e ai ei ao ou an en ang eng ong i ie iao iu ian in iang ing u uo uan ü üe"},
            {"l", "a o e ai ei ao ou an ang eng ong i ia ie iao iu ian in iang ing u uo uan un ü üe"},
            {"g", "a e ai ei ao ou an en ang eng ong u ua uo uai ui uan un uang"},
            {"k", "a e ai ei ao ou an en ang eng ong u ua uo uai ui uan un uang"},
            {"h", "a e ai ei ao ou an en ang eng ong u ua uo uai ui uan un uang"},
            {"j", "i ia ie iao iu ian in iang ing iong ü üe üan ün u ue uan un"},
            {"q", "i ia ie iao iu ian in iang ing iong ü üe üan ün u ue uan un"},
            {"x", "i ia ie iao iu ian in iang ing iong ü üe üan ün u ue uan un"},
            {"z", "a e i ai ei ao ou an en ang eng ong u uo ui uan un"},
            {"c", "a e i ai ei ao ou an en ang eng ong u uo ui uan un"},
            {"s", "a e i ai ei ao ou an en ang eng ong u uo ui uan un"},
    };

    static boolean valid(String ini, String fin) {
        for (String[] row : VALID) {
            if (row[0].equals(ini)) return (" " + row[1] + " ").contains(" " + fin + " ");
        }
        return false;
    }

    /** 每一关：能出的声母，能出的韵母，干扰用的韵母（先用本关学过的，不够再用 EXTRA 补）。 */
    static final String[] LV_INI = {
            "bpmf", "dtnl", "gkh", "jqxzcs",
            "bpmfdtnlgkhjqxzcs", "bpmfdtnlgkhjqxzcs", "bpmfdtnlgkhjqxzcs"};
    private static final String SINGLE = "a o e i u ü";
    static final String[] LV_FIN = {
            SINGLE, SINGLE, SINGLE, SINGLE,
            "ai ei ao ou", "an en ang eng ong in ing",
            SINGLE + " ai ei ao ou an en ang eng ong in ing"};
    static final String[] LV_POOL = {
            SINGLE, SINGLE, SINGLE, SINGLE,
            "ai ei ao ou " + SINGLE, "an en ang eng ong in ing", SINGLE + " ai ei ao ou an en ang eng ong in ing"};
    /** 本关的干扰韵母不够用时，从这里补（都是常见的、认得出的韵母）。 */
    static final String EXTRA = "ai ei ao ou an en ang eng ong ua ui uo ia ie in ing";
    /** 宝宝模式的三关就是前三关。 */
    static final int BABY_LEVELS = 3;
    static final int LEVELS = LV_INI.length;
    /** 最后一关会出“反过来”的题：车厢上是韵母，要挂对声母。 */
    static final int SWAP_LEVEL = 6;

    // 声母, 韵母, 带声调音节, 汉字, 词, 图
    static final String[][] E = {
            // ---- b p m f（单韵母）----
            {"b", "a", "bà", "爸", "爸爸", "👨"},
            {"b", "i", "bí", "鼻", "鼻子", "👃"},
            {"b", "o", "bō", "菠", "菠萝", "🍍"},
            {"p", "a", "pà", "怕", "害怕", "😱"},
            {"p", "i", "pí", "皮", "皮鞋", "👞"},
            {"p", "o", "pō", "泼", "泼水", "💦"},
            {"p", "u", "pú", "葡", "葡萄", "🍇"},
            {"m", "a", "mā", "妈", "妈妈", "👩"},
            {"m", "a", "mǎ", "马", "小马", "🐴"},
            {"m", "i", "mǐ", "米", "米饭", "🍚"},
            {"m", "o", "mó", "蘑", "蘑菇", "🍄"},
            {"m", "u", "mù", "木", "树木", "🌳"},
            {"f", "u", "fú", "福", "福字", "🏮"},
            // ---- d t n l ----
            {"d", "a", "dà", "大", "大象", "🐘"},
            {"d", "i", "dì", "弟", "弟弟", "🧒"},
            {"d", "u", "dú", "读", "读书", "📖"},
            {"t", "u", "tù", "兔", "兔子", "🐰"},
            {"t", "i", "tī", "踢", "踢球", "⚽"},
            {"t", "a", "tǎ", "塔", "铁塔", "🗼"},
            {"n", "i", "nǐ", "你", "你好", "👋"},
            {"n", "ü", "nǚ", "女", "女孩", "👧"},
            {"l", "u", "lù", "鹿", "小鹿", "🦌"},
            {"l", "ü", "lǜ", "绿", "绿叶", "🍀"},
            {"l", "i", "lí", "梨", "梨子", "🍐"},
            {"l", "e", "lè", "乐", "音乐", "🎵"},
            // ---- g k h ----
            {"g", "e", "gē", "歌", "唱歌", "🎤"},
            {"g", "u", "gǔ", "鼓", "大鼓", "🥁"},
            {"k", "a", "kā", "咖", "咖啡", "☕"},
            {"k", "u", "kù", "裤", "裤子", "👖"},
            {"k", "u", "kū", "哭", "哭了", "😭"},
            {"h", "e", "hē", "喝", "喝水", "🥤"},
            {"h", "e", "hé", "河", "小河", "🏞"},
            {"h", "u", "hú", "狐", "狐狸", "🦊"},
            {"h", "u", "hǔ", "虎", "老虎", "🐯"},
            {"h", "a", "hā", "哈", "哈哈", "😄"},
            // ---- j q x z c s ----
            {"j", "i", "jī", "鸡", "小鸡", "🐔"},
            {"j", "ü", "jú", "橘", "橘子", "🍊"},
            {"q", "i", "qī", "七", "七个", "7️⃣"},
            {"q", "i", "qì", "气", "气球", "🎈"},
            {"q", "i", "qí", "骑", "骑车", "🚴"},
            {"x", "i", "xī", "西", "西瓜", "🍉"},
            {"x", "i", "xǐ", "洗", "洗澡", "🛁"},
            {"z", "i", "zì", "字", "写字", "🔤"},
            {"s", "e", "sè", "色", "颜色", "🎨"},
            {"s", "i", "sì", "四", "四个", "4️⃣"},
            // ---- 复韵母 ai ei ao ou ----
            {"b", "ai", "bǎi", "百", "一百", "💯"},
            {"b", "ei", "bēi", "杯", "茶杯", "🍵"},
            {"b", "ao", "bǎo", "宝", "宝石", "💎"},
            {"p", "ai", "pái", "牌", "扑克牌", "🃏"},
            {"p", "ao", "pǎo", "跑", "跑步", "🏃"},
            {"m", "ao", "māo", "猫", "小猫", "🐱"},
            {"m", "ei", "méi", "玫", "玫瑰", "🌹"},
            {"f", "ei", "fēi", "飞", "飞机", "✈️"},
            {"d", "ai", "dài", "戴", "戴帽子", "👒"},
            {"d", "ao", "dǎo", "岛", "小岛", "🏝"},
            {"t", "ai", "tài", "太", "太阳", "☀️"},
            {"t", "ou", "tóu", "投", "投篮", "🏀"},
            {"n", "ai", "nǎi", "奶", "牛奶", "🥛"},
            {"n", "ao", "nǎo", "脑", "大脑", "🧠"},
            {"l", "ei", "lèi", "累", "好累", "😫"},
            {"l", "ao", "lǎo", "老", "老人", "👴"},
            {"l", "ou", "lóu", "楼", "高楼", "🏢"},
            {"g", "ou", "gǒu", "狗", "小狗", "🐶"},
            {"g", "ao", "gāo", "糕", "蛋糕", "🍰"},
            {"k", "ou", "kǒu", "口", "开口", "👄"},
            {"k", "ao", "kǎo", "考", "考试", "📝"},
            {"h", "ai", "hǎi", "海", "大海", "🌊"},
            {"h", "ei", "hēi", "黑", "黑色", "⚫"},
            {"h", "ao", "hǎo", "好", "真好", "👍"},
            {"h", "ou", "hóu", "猴", "猴子", "🐵"},
            {"z", "ao", "zǎo", "早", "早上", "🌅"},
            {"z", "ou", "zǒu", "走", "走路", "🚶"},
            {"c", "ai", "cài", "菜", "青菜", "🥦"},
            {"c", "ao", "cǎo", "草", "小草", "🌱"},
            {"s", "ai", "sài", "赛", "比赛", "🏆"},
            // ---- 鼻韵母 an en ang eng ong in ing ----
            {"p", "ing", "píng", "苹", "苹果", "🍎"},
            {"m", "en", "mén", "门", "大门", "🚪"},
            {"m", "an", "màn", "慢", "慢慢", "🐌"},
            {"m", "eng", "mèng", "梦", "做梦", "💭"},
            {"f", "eng", "fēng", "蜂", "蜜蜂", "🐝"},
            {"f", "an", "fàn", "饭", "吃饭", "🍱"},
            {"d", "eng", "dēng", "灯", "电灯", "💡"},
            {"d", "an", "dàn", "蛋", "鸡蛋", "🥚"},
            {"d", "ong", "dōng", "冬", "冬天", "⛄"},
            {"t", "ang", "tāng", "汤", "喝汤", "🍲"},
            {"t", "ing", "tīng", "听", "听音乐", "👂"},
            {"t", "eng", "téng", "疼", "好疼", "🤕"},
            {"n", "an", "nán", "男", "男孩", "👦"},
            {"n", "eng", "néng", "能", "真能干", "💪"},
            {"l", "an", "lán", "蓝", "蓝色", "🔵"},
            {"l", "ong", "lóng", "龙", "小龙", "🐉"},
            {"l", "in", "lín", "林", "树林", "🌲"},
            {"l", "ing", "líng", "铃", "铃铛", "🔔"},
            {"g", "ong", "gōng", "弓", "弓箭", "🏹"},
            {"k", "an", "kàn", "看", "看书", "👀"},
            {"h", "ong", "hóng", "红", "红色", "❤️"},
            {"h", "ang", "háng", "航", "航天", "🚀"},
            {"c", "an", "cān", "餐", "午餐", "🍽"},
            {"s", "an", "sān", "三", "三个", "3️⃣"},
            {"j", "ing", "jīng", "鲸", "鲸鱼", "🐳"},
            {"j", "in", "jīn", "金", "金牌", "🥇"},
            {"q", "ing", "qīng", "青", "青蛙", "🐸"},
            {"x", "ing", "xīng", "星", "星星", "⭐"},
            {"x", "in", "xīn", "心", "爱心", "💗"},
            {"q", "in", "qín", "琴", "钢琴", "🎹"},
    };

    static boolean contains(String list, String item) {
        return (" " + list + " ").contains(" " + item + " ");
    }

    static boolean has(String chars, String ch) { return chars.contains(ch); }

    /** 这一关能出的题（下标）。 */
    static ArrayList<Integer> pool(int level) {
        ArrayList<Integer> out = new ArrayList<>();
        for (int i = 0; i < E.length; i++) {
            if (has(LV_INI[level], E[i][0]) && contains(LV_FIN[level], E[i][1])) out.add(i);
        }
        return out;
    }

    /** 要挂的车厢有哪些：第 0 个是正确答案，后面是拼不成的干扰项（swap 时选项是声母）。可能比 n 少。 */
    static ArrayList<String> options(int e, boolean swap, int n, int level, Random r) {
        String ini = E[e][0], fin = E[e][1];
        ArrayList<String> out = new ArrayList<>();
        if (swap) {
            out.add(ini);
            ArrayList<String> c = new ArrayList<>();
            for (String i : INITIALS) if (!valid(i, fin)) c.add(i);
            Collections.shuffle(c, r);
            for (String i : c) if (out.size() < n) out.add(i);
            return out;
        }
        out.add(fin);
        ArrayList<String> c = new ArrayList<>(), extra = new ArrayList<>();
        for (String f : LV_POOL[level].split(" ")) if (!valid(ini, f) && !f.equals(fin)) c.add(f);
        for (String f : EXTRA.split(" ")) if (!valid(ini, f) && !c.contains(f)) extra.add(f);
        Collections.shuffle(c, r);
        Collections.shuffle(extra, r);
        for (String f : c) if (out.size() < n) out.add(f);
        for (String f : extra) if (out.size() < n) out.add(f);
        return out;
    }

    /** 反过来的题要凑够 n 个才出。 */
    static boolean canSwap(int e, int n) {
        int cnt = 0;
        for (String i : INITIALS) if (!valid(i, E[e][1])) cnt++;
        return cnt >= n - 1;
    }
}
