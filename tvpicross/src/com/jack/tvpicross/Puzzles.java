package com.jack.tvpicross;

/** 填格画的题目：全部原创像素图，生成脚本已用逐行推理求解器验证（每张都能只靠行列推理解出唯一答案）。
 * '.' 是空格，字母是揭晓后的颜色（见 PicrossActivity.colorOf）。 */
final class Puzzles {
    private Puzzles() { }

    static final String[] NAMES = {"爱心", "小树", "笑脸", "小房子", "小花", "小船", "小猫", "蘑菇", "小鱼", "杯子", "钥匙", "小鸭子", "小火箭", "小汽车", "雨伞", "冰淇淋", "蝴蝶", "小乌龟", "太阳", "小兔子", "青蛙", "小猪", "小鲸鱼", "小熊", "帆船", "小鸟", "西瓜", "小蜗牛", "城堡", "熊猫", "火车", "猫头鹰", "鹦鹉", "花朵盆栽"};
    static final String[] EMOJI = {"❤", "🌲", "😊", "🏠", "🌼", "⛵", "🐱", "🍄", "🐟", "☕", "🔑", "🐤", "🚀", "🚗", "☂", "🍦", "🦋", "🐢", "☀", "🐰", "🐸", "🐷", "🐳", "🐻", "⛵", "🐦", "🍉", "🐌", "🏰", "🐼", "🚂", "🦉", "🐦", "🌷"};
    static final String[][] ART = {
            {".R.R.", "RRRRR", "RRRRR", ".RRR.", "..R.."},   // 爱心
            {"..G..", ".GGG.", "GGGGG", "..N..", ".NNN."},   // 小树
            {".YYY.", "YKYKY", "YYYYY", "YKKKY", ".YYY."},   // 笑脸
            {"..R..", ".RRR.", "RRRRR", ".NCN.", ".NNN."},   // 小房子
            {".PPP.", "PPYPP", ".PPP.", "..G..", ".GGG."},   // 小花
            {"..R..", "..RR.", "..RRR", "NNNNN", "NNNN."},   // 小船
            {"OO.OO", "OOOOO", "OKOKO", "OOPOO", ".OOO."},   // 小猫
            {".RRR.", "RWRWR", "RRRRR", ".SSS.", ".SSS."},   // 蘑菇
            {".BB..", "BBBBB", "BKBB.", "BBBBB", ".BB.."},   // 小鱼
            {"NNNN.", "NNNNN", "NNNN.", "NNNN.", ".NN.."},   // 杯子
            {"YYY..", "Y.YYY", "YYY.Y", ".....", "....."},   // 钥匙
            {"..YYY...", ".YYKYOO.", ".YYYYOO.", "..YYY...", "YYYYYYY.", "YYYYYYYY", ".YYYYYY.", "BBBBBBBB"},   // 小鸭子
            {"...RR...", "..RRRR..", "..ECCE..", "..EEEE..", "..ECCE..", ".REEEER.", "RR.OO.RR", "...YY..."},   // 小火箭
            {"........", "..RRRR..", ".RCRRCR.", "RRRRRRRR", "RRRRRRRR", ".KK..KK.", ".KK..KK.", "........"},   // 小汽车
            {"...VV...", ".VVVVVV.", "VVVVVVVV", "VV.N..VV", "...N....", "...N....", "...N.N..", "....N..."},   // 雨伞
            {"..PPPP..", ".PPPPPP.", ".PPPPPP.", "OOOOOOOO", ".OOOOOO.", "..OOOO..", "...OO...", "...OO..."},   // 冰淇淋
            {"VV....VV", "VVV..VVV", "VPVKKVPV", "VVVKKVVV", ".VVKKVV.", "VVVKKVVV", "VVV..VVV", ".V....V."},   // 蝴蝶
            {"........", "..GGGG..", ".GLGGLG.", "GGGGGGLL", "GGGGGGLK", ".L.LL.L.", "........", "........"},   // 小乌龟
            {"...OO...", ".O....O.", "..YYYY..", "OYYYYYYO", "OYYYYYYO", "..YYYY..", ".O....O.", "...OO..."},   // 太阳
            {".E..E...", ".E..E...", ".EEEE...", "EKEEKE..", "EEPPEE..", ".EEEE...", "EEEEEEE.", "EEEEEEEE"},   // 小兔子
            {".GG..GG.", "GKG..GKG", "GGGGGGGG", "GGGGGGGG", "GRRRRRRG", ".GGGGGG.", "G.G..G.G", "........"},   // 青蛙
            {".PP....PP.", "PPP....PPP", "PPPPPPPPPP", "PPKPPPPKPP", "PPPPPPPPPP", "PPPRRRRPPP", "PPPRKKRPPP", "PPPRRRRPPP", ".PPPPPPPP.", "..PPPPPP.."},   // 小猪
            {"...C..C...", "....CC....", "....C.....", "..BBBBB..B", ".BBBBBBB.B", "BBKBBBBBBB", "BBBBBBBBB.", "CCCCCBBB..", ".CCCCCC...", ".........."},   // 小鲸鱼
            {"NN......NN", "NNNNNNNNNN", ".NNNNNNNN.", ".NKNNNNKN.", ".NNNSSNNN.", ".NNSKKSNN.", ".NNNSSNNN.", "..NNNNNN..", ".NNNNNNNN.", "NNN.NN.NNN"},   // 小熊
            {"....R.....", "....RR....", "....RRR...", "...ERRRR..", "..EERRRRR.", ".EEERRRRRR", "....N.....", "NNNNNNNNNN", ".NNNNNNNN.", "BBBBBBBBBB"},   // 帆船
            {"..........", "...CCC....", "..CCKCC...", ".CCCCCCOO.", "CCCCCCC...", "CCCCCCC...", ".CCCCCC...", "..CCCC....", "...O.O....", "..OO.OO..."},   // 小鸟
            {"..........", "..........", "RRRRRRRRRR", "RKRRKRRKRR", ".RRRRRRRR.", ".RRKRRKRR.", "..RRRRRR..", "..LLLLLL..", "...GGGG...", ".........."},   // 西瓜
            {"..........", "...NNNN...", ".NNOOOON..", ".NOONNON..", ".NONONON..", ".NONNOON.K", "..NOOON..Y", "..NNNN..YY", "YYYYYYYYYY", ".YYYYYYYY."},   // 小蜗牛
            {"R...R...R.", "E.E.E.E.E.", "EEEEEEEEE.", "EEEEEEEEE.", "EECEEECEE.", "EEEEEEEEE.", "EEEENEEEE.", "EEENNNEEE.", "EEENNNEEE.", "GGGGGGGGGG"},   // 城堡
            {"..KK.......KK..", ".KKKK.....KKKK.", ".KKEEEEEEEEEKK.", "..EEEEEEEEEEE..", ".EEEEEEEEEEEEE.", ".EEKKEEEEEKKEE.", "EEKKKKEEEKKKKEE", "EEKEKKEEEKKEKEE", "EEEKKEEEEEKKEEE", "EEEEEEKKKEEEEEE", "EEEEEEEKEEEEEEE", ".EEEEKEEEKEEEE.", ".EEEEEKKKEEEEE.", "..EEEEEEEEEEE..", "....EEEEEEE...."},   // 熊猫
            {"...............", "..EE...........", "..EE...RRRRRR..", ".EEEE..RCCCCR..", ".KKKK..RCCCCR..", "..RR...RRRRRR..", "RRRRRRRRRRRRRR.", "RRRRRRRRRRRRRR.", "RYYRRRRRRRRRRR.", "RRRRRRRRRRRRRR.", "RRRRRRRRRRRRRRR", ".KK..KK...KK...", "KKKKKKKK.KKKK..", ".KK..KK...KK...", "EEEEEEEEEEEEEEE"},   // 火车
            {"..N.........N..", "..NN.......NN..", "..NNNNNNNNNNN..", ".NNNNNNNNNNNNN.", ".NWWWNNNNNWWWN.", "NWWKWWNNNWWKWWN", "NWKKKWNNNWKKKWN", "NWWKWWNONWWKWWN", "NNWWWNNONNWWWNN", "NNNNNNNNNNNNNNN", "NNNSSSSSSSSSNNN", ".NNSNSNSNSNSNN.", ".NNSSSSSSSSSNN.", "..NNNNNNNNNNN..", "...OO.....OO..."},   // 猫头鹰
            {"......GGGG.....", ".....GGGGGG....", "....GGKGGGGG...", "....GGGGGGGGG..", "...YYGGGGGGGG..", "...YYYGGGGGRG..", "....YYGGGGRRG..", ".......GGRRRG..", "......GGGRRRG..", ".....GGGRRRRG..", "....GGGGRRRRG..", "NNNNNNNNNNNNNNN", ".......BB.BB...", "........BBBB...", "........B..B..."},   // 鹦鹉
            {"....P....P.....", "...PPP..PPP....", "..PPYPP.PYPP...", "...PPP..PPP....", "....G....G.....", "....G..V.G.....", "..GGG.VVVGGG...", "...GG.VYVGG....", "....GG.G.G.....", ".....GGGGG.....", "..OOOOOOOOOOO..", "...OOOOOOOOO...", "...OOOOOOOOO...", "....OOOOOOO....", ".....OOOOO....."},   // 花朵盆栽
    };
}
