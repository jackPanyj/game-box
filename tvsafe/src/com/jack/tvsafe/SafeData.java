package com.jack.tvsafe;

/** 安全小卫士的题库（纯 Java，方便自测）。每一条：画面（emoji）、一句话、做得对不对、答完后的正面小提示。 */
final class SafeData {
    private SafeData() { }

    static final int TRAFFIC = 0, STRANGER = 1, DANGER = 2;

    // 组, 画面, 句子, 对(1)/不对(0), 宝宝模式也出(1), 小提示
    private static final Object[][] ITEMS = {
            // ---- 出行 ----
            {TRAFFIC, "🚦✋", "红灯亮了，我停下来等一等", 1, 1, "真棒！红灯停，绿灯行。"},
            {TRAFFIC, "🚦🏃", "红灯亮了，我快点跑过去", 0, 1, "红灯要停下来，等绿灯再走。"},
            {TRAFFIC, "🚸👦", "过马路走斑马线", 1, 1, "对啦！斑马线上车子会让我们。"},
            {TRAFFIC, "👀🚗", "过马路先看左边，再看右边", 1, 0, "真棒！看清楚没有车再走。"},
            {TRAFFIC, "🚗🔒", "坐车要系好安全带", 1, 1, "对啦！安全带保护我们。"},
            {TRAFFIC, "🚗🙆", "坐车时把头伸出窗外", 0, 0, "头和手都要放在车里面。"},
            {TRAFFIC, "🚲👷", "骑车要戴好头盔", 1, 0, "真棒！头盔保护小脑袋。"},
            {TRAFFIC, "⚽🚗", "在马路上踢球", 0, 1, "马路上有车，去公园玩吧。"},
            {TRAFFIC, "📱🚶", "过马路时低头玩手机", 0, 0, "过马路要抬头看路。"},
            {TRAFFIC, "👧🤝", "过马路时拉着大人的手", 1, 1, "对啦！大人的手最安全。"},
            {TRAFFIC, "🚌👦", "等公共汽车站在人行道上", 1, 0, "真棒！离马路远一点。"},
            {TRAFFIC, "🚗🏃", "追着开动的汽车跑", 0, 0, "汽车跑得很快，不追车。"},
            // ---- 陌生人 ----
            {STRANGER, "🍬🙅", "陌生人给我糖，我不要", 1, 1, "真棒！不拿陌生人的东西。"},
            {STRANGER, "🚶🚶", "跟着陌生人去玩", 0, 1, "不跟陌生人走，要和爸爸妈妈在一起。"},
            {STRANGER, "👮🆘", "走丢了，找警察叔叔帮忙", 1, 1, "对啦！警察叔叔会帮我们。"},
            {STRANGER, "🏠❓", "告诉陌生人我家的地址", 0, 0, "家里的地址只告诉信任的大人。"},
            {STRANGER, "🚪❓", "有人敲门，先问爸爸妈妈", 1, 0, "真棒！不随便给陌生人开门。"},
            {STRANGER, "📞👧", "记住爸爸妈妈的电话号码", 1, 0, "对啦！有事可以打给他们。"},
            {STRANGER, "🍭🏃", "陌生人说有好玩的，我偷偷跟去", 0, 0, "要先告诉爸爸妈妈，不偷偷跟去。"},
            {STRANGER, "🙋🏠", "出门玩要告诉爸爸妈妈", 1, 1, "真棒！让大人知道我在哪里。"},
            {STRANGER, "📣😮", "有人想带我走，我大声喊", 1, 0, "对啦！大声喊，找身边的大人。"},
            {STRANGER, "🌙🚶", "天黑了，一个人在外面玩", 0, 0, "天黑了要回家，和大人在一起。"},
            // ---- 电、火、水 ----
            {DANGER, "🔌💧", "湿着手去摸插座", 0, 1, "湿手碰电很危险，要离插座远一点。"},
            {DANGER, "🔥🙅", "我不玩打火机和火柴", 1, 1, "真棒！火是大人用的。"},
            {DANGER, "🔥🏃", "着火了，快跑出去找大人", 1, 0, "对啦！先跑到安全的地方。"},
            {DANGER, "🏊👨", "游泳要有大人陪着", 1, 1, "真棒！下水一定要有大人。"},
            {DANGER, "🌊🙈", "自己偷偷去河里游泳", 0, 1, "水里很危险，要大人陪着才行。"},
            {DANGER, "☕🙅", "热水和热汤，我不乱碰", 1, 0, "对啦！烫的东西离远一点。"},
            {DANGER, "🔌🔧", "往插座里塞东西", 0, 0, "插座里有电，什么都不能塞。"},
            {DANGER, "💊🙅", "药不是糖，我不乱吃", 1, 0, "真棒！吃药要听大人的话。"},
            {DANGER, "🔥👃", "闻到烟味，告诉大人", 1, 0, "对啦！大人会来想办法。"},
            {DANGER, "⚡🏠", "打雷了，我躲到屋子里", 1, 0, "真棒！屋子里最安全。"},
            {DANGER, "🍳👨", "炒菜用火，让大人来", 1, 1, "对啦！厨房的火让大人管。"},
            {DANGER, "🔥👦", "一个人在厨房里玩火", 0, 0, "厨房的火要让大人来管。"},
            {DANGER, "✂️🔌", "用剪刀去剪电线", 0, 0, "电线里有电，我不去碰。"},
            {DANGER, "🌊👦", "没有大人，我自己去水边玩", 0, 1, "水边很危险，要和大人一起去。"},
    };

    static int count() { return ITEMS.length; }
    static int group(int i) { return (Integer) ITEMS[i][0]; }
    static String scene(int i) { return (String) ITEMS[i][1]; }
    static String text(int i) { return (String) ITEMS[i][2]; }
    static boolean good(int i) { return (Integer) ITEMS[i][3] == 1; }
    static boolean baby(int i) { return (Integer) ITEMS[i][4] == 1; }
    static String why(int i) { return (String) ITEMS[i][5]; }

    /** 过红绿灯的口诀 / 看灯题：灯 0 红 1 黄 2 绿。 */
    static final String[] LAMP_ASK = {"要停下来的是哪个灯？", "要等一等的是哪个灯？", "可以走的是哪个灯？"};

    /** 自测。返回 null 表示没问题。 */
    static String verify() {
        int[] per = new int[3], goodCount = new int[3];
        java.util.HashSet<String> texts = new java.util.HashSet<>(), scenes = new java.util.HashSet<>();
        int babyGood = 0, babyBad = 0;
        for (int i = 0; i < count(); i++) {
            if (ITEMS[i].length != 6) return "第 " + i + " 条字段数不对";
            int g = group(i);
            if (g < 0 || g > 2) return "组不对 " + i;
            per[g]++;
            if (good(i)) goodCount[g]++;
            if (!texts.add(text(i))) return "句子重复 " + text(i);
            if (!scenes.add(scene(i))) return "画面重复 " + scene(i);
            if (text(i).length() < 5 || text(i).length() > 16) return "句子长度不合适 " + text(i);
            if (why(i).length() < 6 || why(i).length() > 22) return "提示长度不合适 " + why(i);
            if (why(i).contains("错") || why(i).contains("失败") || why(i).contains("笨")) return "提示不够鼓励 " + why(i);
            if (baby(i)) { if (good(i)) babyGood++; else babyBad++; }
            // 对的句子是正面行为，提示以夸奖开头；不对的句子提示是正面引导
            if (good(i) && !(why(i).startsWith("真棒") || why(i).startsWith("对啦"))) return "夸奖的开头不对 " + why(i);
        }
        for (int g = 0; g < 3; g++) {
            if (per[g] < 9) return "组 " + g + " 题太少";
            if (goodCount[g] < per[g] / 3 || goodCount[g] > per[g] * 2 / 3 + 1) return "组 " + g + " 对错比例失衡";
        }
        if (babyGood < 3 || babyBad < 3 || babyGood + babyBad < 10) return "宝宝题太少或对错失衡";
        return null;
    }
}
