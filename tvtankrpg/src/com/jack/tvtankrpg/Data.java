package com.jack.tvtankrpg;

/**
 * 数据表（纯 Java）：怪物、遇怪表、道具、车库升级、对话。
 * 怪物和名字全部原创：果冻、小机器人、友好的沙虫……被打败就变成星星飞走。
 */
final class Data {
    private Data() { }

    // ---------------------------------------------------------------- 怪物外形
    static final int K_GOO = 0, K_BUG = 1, K_SHROOM = 2, K_BAT = 3, K_ROCK = 4, K_BIRD = 5, K_STUMP = 6, K_WORM = 7,
            K_CACTUS = 8, K_SOLAR = 9, K_DRILL = 10, K_DOGBOT = 11, K_DUCK = 12, K_BOX = 13, K_GUARD = 14, K_UFO = 15,
            K_BEAR = 16, K_BLIMP = 17, K_CRAB = 18, K_GIANT = 19;

    // ---------------------------------------------------------------- 怪物表
    static final String[] M_NAME = {
            "果冻球", "螺丝虫", "蹦蹦菇",
            "灯笼蝙蝠", "石头宝宝",
            "罐头鸟", "泡泡果冻", "树墩墩",
            "沙沙虫", "刺刺球", "晒晒宝",
            "钻头鼹鼠", "水晶果冻",
            "发条狗", "铁皮鸭", "弹簧箱",
            "守门机器人", "迷你飞碟",
            "大胃果冻王", "呼噜大铁熊", "沙丘大嘴虫", "雷雷飞艇", "钢铁大螃蟹", "咕噜巨像",
    };
    static final int[] M_KIND = {
            K_GOO, K_BUG, K_SHROOM, K_BAT, K_ROCK, K_BIRD, K_GOO, K_STUMP, K_WORM, K_CACTUS, K_SOLAR,
            K_DRILL, K_GOO, K_DOGBOT, K_DUCK, K_BOX, K_GUARD, K_UFO,
            K_GOO, K_BEAR, K_WORM, K_BLIMP, K_CRAB, K_GIANT,
    };
    static final int[] M_COLOR = {
            0xFF8BC34A, 0xFF90A4AE, 0xFFEF5350, 0xFFFFB74D, 0xFFA1887F, 0xFF4DD0E1, 0xFF64B5F6, 0xFF8D6E63,
            0xFFFFD54F, 0xFF66BB6A, 0xFFFFCA28, 0xFFFF8A65, 0xFFB39DDB, 0xFFBCAAA4, 0xFFFFF176, 0xFFE57373,
            0xFF78909C, 0xFF80CBC4,
            0xFFAED581, 0xFF8D99AE, 0xFFFFB300, 0xFF7986CB, 0xFFFF7043, 0xFF9575CD,
    };
    static final int[] M_HP = {14, 12, 18, 30, 40, 50, 58, 70, 95, 85, 105, 130, 120, 165, 155, 185, 220, 200, 260, 620, 950, 1300, 1800, 2600};
    static final int[] M_ATK = {6, 7, 6, 11, 10, 17, 15, 18, 27, 30, 26, 37, 35, 48, 52, 46, 58, 62, 20, 42, 60, 74, 90, 102};
    static final int[] M_DEF = {0, 2, 1, 3, 6, 5, 4, 7, 10, 9, 13, 14, 16, 18, 17, 22, 24, 20, 3, 9, 13, 17, 22, 26};
    static final int[] M_EXP = {4, 4, 5, 8, 9, 14, 15, 17, 26, 26, 28, 36, 36, 50, 50, 55, 70, 70, 80, 200, 400, 600, 900, 0};
    static final int[] M_GOLD = {6, 7, 8, 12, 12, 18, 18, 20, 30, 30, 34, 40, 40, 55, 55, 60, 70, 70, 300, 600, 1000, 1500, 2000, 0};
    static final int BOSS_FIRST = 18, FINAL = 23;

    static boolean isBoss(int id) { return id >= BOSS_FIRST; }

    /** 普通攻击的说法（按外形）。 */
    static String verb(int kind) {
        switch (kind) {
            case K_GOO: return "弹了过来！";
            case K_BUG: case K_DRILL: return "发射小螺丝！";
            case K_SHROOM: return "撒出孢子粉！";
            case K_BAT: return "扑扇翅膀！";
            case K_ROCK: case K_BOX: return "滚了过来！";
            case K_BIRD: case K_DUCK: return "啄啄啄！";
            case K_STUMP: return "甩了甩树枝！";
            case K_WORM: return "喷出沙子！";
            case K_CACTUS: return "滚来滚去！";
            case K_SOLAR: return "发射阳光！";
            case K_DOGBOT: return "汪汪冲过来！";
            case K_GUARD: return "挥动小手臂！";
            case K_UFO: return "发射泡泡光！";
            default: return "撞了过来！";
        }
    }

    /** 悬赏怪的大招（每 3 回合放一次）。 */
    static final String[] BOSS_MOVE = {"果冻弹弹", "呼噜冲撞", "沙子喷泉", "雷雷电光", "大钳子夹夹", "咕噜光波"};

    // ---------------------------------------------------------------- 遇怪表（下标是 MapData.area）
    static final int[][] AREA_MON = {
            {0, 1, 2}, {0, 1, 2}, {3, 4, 0}, {5, 6, 7}, {8, 9, 10}, {11, 12, 10}, {13, 14, 15}, {16, 17, 15},
    };
    static final int[] AREA_MAXN = {2, 2, 3, 3, 3, 3, 3, 3};

    // ---------------------------------------------------------------- 道具
    static final int IT_REPAIR = 0, IT_RICE = 1, IT_SHELLS = 2, IT_BIGREPAIR = 3;
    static final String[] ITEM_NAME = {"修理包", "饭团", "炮弹箱", "大修理包"};
    static final String[] ITEM_ICON = {"🔧", "🍙", "📦", "🔩"};
    static final String[] ITEM_DESC = {"坦克修好一半", "大家恢复体力", "炮弹 +10", "坦克全修好"};
    static final int[] ITEM_PRICE = {30, 12, 40, 150};
    /** 各村镇的道具店卖什么。 */
    static final int[][] SHOP = {{}, {0, 1, 2}, {0, 1, 2}, {0, 1, 2, 3}, {0, 1, 2, 3}};

    // ---------------------------------------------------------------- 车库升级
    static final int MAX_LV = 8;
    static final String[] CANNON_NAME = {"小豆炮", "啾啾炮", "砰砰炮", "大砰砰炮", "闪电炮", "彩虹炮", "流星炮", "超新星炮"};
    static final String[] ARMOR_NAME = {"纸板甲", "木板甲", "铁皮甲", "钢板甲", "厚钢甲", "晶石甲", "星光甲", "无敌甲"};
    static final String[] ENGINE_NAME = {"小马达", "二号马达", "小涡轮", "双涡轮", "小火箭", "双火箭", "喷气机", "光速机"};
    /** 各村镇的车库最高能升到几级。 */
    static final int[] TOWN_CAP = {0, 3, 5, 7, 8};

    /** 从 lv 升到 lv+1 要多少钱。 */
    static int upPrice(int lv) { return 50 * lv * lv + 30 * lv; }

    static int innPrice(int town) { return 8 * town; }

    // ---------------------------------------------------------------- 对话（“名字|话”）
    static final String[][] TALK = {
            {"村长奶奶|乱糟糟博士的机器人到处捣蛋。", "村长奶奶|它们不坏，就是太调皮啦。", "村长奶奶|把它们打成小星星，它们就乖乖回家了！"},
            {"小胖|山洞里有个超大的果冻！", "小胖|听说还有一只小狗被困在里面……"},
            {"花花|坦克开不进森林哦。", "花花|下车走路，才能找到森林里的宝箱！"},
            {"小美|我是机械师小美！", "小美|带我一起去冒险吧，我会帮你修坦克！", "|小美加入了队伍！"},
            {"钓鱼爷爷|大铁熊在桥边睡觉，呼噜声好大。", "钓鱼爷爷|打败它才能过河哦。"},
            {"豆丁|河对面是沙漠，好热好热！", "豆丁|记得多买几个修理包。"},
            {"骆驼爷爷|沙丘大嘴虫挡住了山谷的路。", "骆驼爷爷|它只是肚子饿了，陪它玩一会儿吧。"},
            {"沙沙|山洞里住着会放电的雷雷飞艇！"},
            {"小石头|车库可以把主炮升得更厉害！"},
            {"好机器人|嘀嘀！我是好机器人。", "好机器人|博士其实很孤单，没人陪他玩。"},
            {"齿轮爷爷|城堡就在东边的山里。", "齿轮爷爷|大螃蟹守着城门，装甲升满了吗？"},
            {"螺母|打败咕噜巨像，大家就安全啦！"},
            {"乱糟糟博士|哈哈哈！你们竟然来到这里！", "乱糟糟博士|快来见识我的咕噜巨像！"},
    };

    static final String[] BOSS_HELLO = {
            "大胃果冻王|咕嘟咕嘟！谁来打扰我吃果冻？",
            "呼噜大铁熊|呼噜……嗯？谁要过桥？",
            "沙丘大嘴虫|啊呜！我好饿，先陪我玩一会儿！",
            "雷雷飞艇|噼里啪啦！雷雷飞艇来也！",
            "钢铁大螃蟹|咔嚓咔嚓！城门由我来守护！",
            "咕噜巨像|咕噜……咕噜噜！",
    };

    static final String[][] BOSS_BYE = {
            {"|果冻王变成星星飞走啦！", "豆豆|汪汪！", "|一只小狗跑了过来，它一直躲在果冻后面。", "|小狗豆豆加入了队伍！"},
            {"|铁熊揉揉眼睛，回家睡觉去了。", "|可以过河啦！"},
            {"|大嘴虫吃饱了，钻进沙子里打呼噜。", "|山谷的路通啦！"},
            {"|雷雷飞艇噼啪一声飞走了。", "|前面就是荒原！"},
            {"|大螃蟹挥挥钳子，让开了城门。", "|进城堡去找乱糟糟博士吧！"},
            {"|咕噜巨像变成了满天的小星星！"},
    };

    static final String[] ENDING = {
            "乱糟糟博士|呜呜……我只是想有人陪我玩。",
            "小星|那我们一起做朋友吧！",
            "小美|你的机器人可以帮大家种花、修房子！",
            "豆豆|汪汪！",
            "乱糟糟博士|真的吗？太好啦！",
            "|从此，机器人都变成了大家的好帮手。",
    };

    static final String[] INTRO = {
            "|这里是晨光村。",
            "村长奶奶|小星，乱糟糟博士的机器人又在到处捣蛋啦！",
            "村长奶奶|开上你的小坦克「圆圆号」，去帮帮大家吧！",
            "村长奶奶|坦克就停在村口，走出村子就能坐上去。",
            "|方向键走路，对着人按 OK 说话。",
    };
}
