package com.jack.tvgames;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * 小游戏盒子：左侧菜单（为你推荐 / 各分类 / 手机手柄 / 家长设置），右边是游戏网格，方向键选、OK 进入。
 * 各个游戏自己不再出现在桌面上，只从这里进。
 */
public class HubActivity extends Activity {
    private static Typeface font;

    /** 盒子和游戏共用的字体：合集包里的霞鹜文楷（assets/font/wenkai.ttf，合成加粗）；没有就用系统粗体。 */
    static Typeface font(Context c) {
        if (font == null) {
            try {
                font = Typeface.create(Typeface.createFromAsset(c.getAssets(), "font/wenkai.ttf"), Typeface.BOLD);
            } catch (RuntimeException e) {
                font = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
            }
        }
        return font;
    }

    private HubView hub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AdbKeeper.onHubOpen(this);   // 开机广播万一被系统拦了，打开盒子时也补一次
        Updater.check(this, false);  // 后台查有没有新版，最多 6 小时一次
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hub = new HubView(this);
        setContentView(hub);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hub.onReturn();
        PhonePad.start(this);
        PhonePad.onChange = new Runnable() {
            @Override public void run() { hub.phoneChanged(); }
        };
        Updater.onChange = new Runnable() {
            @Override public void run() { hub.updateChanged(); }
        };
    }

    @Override
    protected void onPause() {
        super.onPause();
        hub.hidden = true;
        PhonePad.onChange = null;
        Updater.onChange = null;
        PhonePad.stop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (hub.phoneCardOpen()) {   // 二维码卡片开着：任意键关掉
            if (event.getRepeatCount() == 0) hub.closePhoneCard();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.getRepeatCount() == 0 && !hub.back()) finish();   // 在右边内容里：先回左侧菜单
            return true;
        }
        if (hub.gridOkDown(keyCode, event)) return true;   // 网格里的 OK：松开才进游戏，长按是收藏
        if (keyCode == KeyEvent.KEYCODE_MENU && event.getRepeatCount() == 0 && hub.menuKey()) return true;
        if (hub.key(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (hub.gridOkUp(keyCode, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private int padDir = -1;
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = e.getAxisValue(MotionEvent.AXIS_X); y = e.getAxisValue(MotionEvent.AXIS_Y); }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) { if (dir >= 0) hub.key(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    // 年级：0 小班 1 中班 2 大班 3 一年级 4 二年级 5 三年级及以上；-1 = 全部（不按年级排）
    static final String[] GRADES = {"小班", "中班", "大班", "一年级", "二年级", "三年级+"};
    // 每个游戏适合的年级范围（最小-最大），见 docs/grade-filter-design.md
    private static final String GRADE_TABLE =
            "dino 0-5,cross 1-5,hop 1-5,maze 1-5,lane 2-5,snow 2-5,flap 2-5,"
            + "carrot 0-5,mole 0-5,ludo 1-5,hoop 1-5,penalty 1-5,quiz 3-5,rungun 2-5,tank 2-5,gomoku 2-5,"
            + "shooter 2-5,garden 3-5,match 2-5,bubble 2-5,snake 2-5,blocks 3-5,"
            + "memory 0-5,simon 0-4,sort 1-5,tangram 1-5,roll 2-5,oneline 2-5,robot 2-5,"
            + "pet 0-3,aquarium 0-5,bakery 0-4,cafe 1-5,farm 0-5,"
            + "shapes 0-1,count 0-2,animal 0-2,vehicle 0-2,body 0-2,diff 0-5,jigsaw 0-5,season 0-2,safe 0-3,"
            + "abc 1-3,hanzi 1-3,note 1-4,word 2-5,flag 2-5,space 2-5,ten 2-3,clock 2-4,calendar 2-4,coin 3-5,"
            + "pinyin 2-3,stroke 3-4,math 3-5,times 4-5,poem 3-5,idiom 3-5,"
            + "firework 0-5,drum 0-5,piano 0-5,dressup 0-3,room 1-5,"
            + "bomb 2-5,racer 1-5,sprint 1-5,pinball 1-5,2048 3-5,sudoku 4-5,hanoi 2-5,light 2-5,reversi 3-5,xiangqi 4-5,"
            + "monster 3-5,ice 1-5,pattern 1-5,who 2-5,compare 0-3,measure 2-4";
    private static final java.util.HashMap<String, int[]> GRADE_RANGE = new java.util.HashMap<>();
    static {
        for (String item : GRADE_TABLE.split(",")) {
            String[] kv = item.trim().split(" "), mm = kv[1].split("-");
            GRADE_RANGE.put("com.jack.tv" + kv[0], new int[]{Integer.parseInt(mm[0]), Integer.parseInt(mm[1])});
        }
    }

    static final class Game {
        final String pkg, cls, name, desc;
        final int minGrade, maxGrade;
        Drawable banner;
        boolean installed;
        boolean inside;   // 合集版：游戏就在盒子这个 APK 里面
        float k = 1, appear;   // 当前缩放、出场进度
        Game(String pkg, String cls, String name, String desc) {
            this.pkg = pkg; this.cls = cls; this.name = name; this.desc = desc;
            int[] g = GRADE_RANGE.get(pkg);
            minGrade = g != null ? g[0] : 0;
            maxGrade = g != null ? g[1] : GRADES.length - 1;
        }
        boolean fits(int grade) { return grade < 0 || (minGrade <= grade && grade <= maxGrade); }
        /** 不适合当前年级时的提示，比如“适合大班起”“适合中班及以下”。 */
        String gradeHint(int grade) {
            if (fits(grade)) return "";
            return grade < minGrade ? "适合" + GRADES[minGrade] + "起" : "适合" + GRADES[maxGrade] + "及以下";
        }
    }

    static class HubView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        // 分类（左侧菜单一项一类）；没装的游戏不显示
        private static final String[] ROW_NAMES = {"🏃  跑跳冒险", "👫  两个人玩", "🎯  瞄准射击", "🧩  消除益智", "🧠  动脑解谜", "♟  棋牌", "🏡  经营养成", "📚  学习启蒙", "🎵  音乐和创意"};
        private static final String[] ROW_SUBS = {"跑起来、跳起来，一路闯关", "两个人一起玩或者比赛", "看准了再出手", "凑一样的就消掉", "动动脑筋解谜题", "和家人或者电脑下一盘", "照顾小动物，经营小店", "数学、语文、英语和生活常识", "弹琴、打鼓、换装、放烟花"};
        private final Game[][] ALL = {
                {
                        new Game("com.jack.tvdino", ".DinoActivity", "小恐龙快跑", "跳过仙人掌和石头，空中还能二段跳"),
                        new Game("com.jack.tvcross", ".CrossActivity", "小鸭过马路", "躲开小汽车，踩着木头过河回家"),
                        new Game("com.jack.tvhop", ".HopActivity", "跳跳冒险", "跑跑跳跳闯关，踩小怪、吃金币、找旗子"),
                        new Game("com.jack.tvmaze", ".MazeActivity", "迷宫吃豆豆", "在迷宫里吃豆豆，别被小云朵抓到"),
                        new Game("com.jack.tvlane", ".LaneActivity", "三道快跑", "换道、跳跃、滑铲，一直往前跑"),
                        new Game("com.jack.tvsnow", ".SnowActivity", "雪球小勇士", "把小怪裹成雪球，踢出去撞倒一串"),
                        new Game("com.jack.tvflap", ".FlapActivity", "扑扑小鸟", "按 OK 扑扇翅膀，从缝里飞过去"),
                        new Game("com.jack.tvbomb", ".BombActivity", "炸弹小子", "放炸弹炸开箱子，找到出口"),
                        new Game("com.jack.tvracer", ".RacerActivity", "小车大赛", "开着小车比赛，抢道具冲第一"),
                        new Game("com.jack.tvsprint", ".SprintActivity", "运动会", "赛跑、跨栏、跳远，拿金牌"),
                        new Game("com.jack.tvmonster", ".MonsterActivity", "小怪物伙伴", "在小镇里走一走，和小怪物交朋友一起冒险"),
                },
                {
                        new Game("com.jack.tvcarrot", ".CarrotActivity", "拔萝卜比赛", "狂按拔萝卜，比谁先拔出来，也能一起拔"),
                        new Game("com.jack.tvmole", ".MoleActivity", "打地鼠", "60 秒敲地鼠，金地鼠加时间，别敲小兔子"),
                        new Game("com.jack.tvludo", ".LudoActivity", "飞行棋", "掷骰子起飞，先让飞机都回家"),
                        new Game("com.jack.tvhoop", ".HoopActivity", "投篮高手", "看准力量，把球投进篮筐"),
                        new Game("com.jack.tvpenalty", ".PenaltyActivity", "点球大战", "瞄准射门，再当一回守门员"),
                        new Game("com.jack.tvhop", ".HopActivity", "跳跳冒险", "跑跑跳跳闯关，踩小怪、吃金币、找旗子"),
                        new Game("com.jack.tvquiz", ".QuizActivity", "抢答小擂台", "两个人抢答，答对加分，答错让给对方"),
                        new Game("com.jack.tvsnow", ".SnowActivity", "雪球小勇士", "把小怪裹成雪球，踢出去撞倒一串"),
                        new Game("com.jack.tvrungun", ".RunGunActivity", "泡泡突击队", "横版闯关，用泡泡枪打机器人，可以两个人"),
                        new Game("com.jack.tvtank", ".TankActivity", "小坦克保卫战", "保护基地，可以两个人一起玩"),
                        new Game("com.jack.tvgomoku", ".GomokuActivity", "五子棋", "五颗连成一线就赢，可以和电脑下"),
                        new Game("com.jack.tvbomb", ".BombActivity", "炸弹小子", "放炸弹炸开箱子，找到出口"),
                        new Game("com.jack.tvracer", ".RacerActivity", "小车大赛", "开着小车比赛，抢道具冲第一"),
                        new Game("com.jack.tvsprint", ".SprintActivity", "运动会", "赛跑、跨栏、跳远，拿金牌"),
                        new Game("com.jack.tvreversi", ".ReversiActivity", "黑白棋", "夹住对方的棋子就能翻过来"),
                        new Game("com.jack.tvxiangqi", ".XiangqiActivity", "中国象棋", "和电脑下象棋，可以悔棋"),
                },
                {
                        new Game("com.jack.tvmole", ".MoleActivity", "打地鼠", "60 秒敲地鼠，金地鼠加时间，别敲小兔子"),
                        new Game("com.jack.tvhoop", ".HoopActivity", "投篮高手", "看准力量，把球投进篮筐"),
                        new Game("com.jack.tvpenalty", ".PenaltyActivity", "点球大战", "瞄准射门，再当一回守门员"),
                        new Game("com.jack.tvshooter", ".ShooterActivity", "星空战机", "驾驶战机打敌机，还有大首领"),
                        new Game("com.jack.tvrungun", ".RunGunActivity", "泡泡突击队", "横版闯关，用泡泡枪打机器人，可以两个人"),
                        new Game("com.jack.tvtank", ".TankActivity", "小坦克保卫战", "保护基地，可以两个人一起玩"),
                        new Game("com.jack.tvgarden", ".GardenActivity", "花园保卫战", "种下小卫士，挡住一波波小虫子"),
                        new Game("com.jack.tvpinball", ".PinballActivity", "弹珠台", "左右拍挡板，别让球掉下去"),
                },
                {
                        new Game("com.jack.tvmatch", ".MatchActivity", "消消乐", "交换相邻的水果，三个连成一线就消掉"),
                        new Game("com.jack.tvbubble", ".BubbleActivity", "泡泡射击", "瞄准发射泡泡，三个一样的颜色就会破"),
                        new Game("com.jack.tvsnake", ".SnakeActivity", "贪吃蛇", "吃得越多越长，别撞到自己"),
                        new Game("com.jack.tvblocks", ".BlocksActivity", "落方块", "拼满一行就消掉"),
                        new Game("com.jack.tv2048", ".Game2048Activity", "2048", "一样的数字合在一起，凑出 2048"),
                },
                {
                        new Game("com.jack.tvmemory", ".MemoryActivity", "记忆翻牌", "翻开卡片，找出一样的两张"),
                        new Game("com.jack.tvsimon", ".SimonActivity", "跟我学", "记住小动物唱的顺序，再唱一遍"),
                        new Game("com.jack.tvsort", ".SortActivity", "颜色排排队", "把同色的球放进同一根试管"),
                        new Game("com.jack.tvtangram", ".TangramActivity", "七巧板", "用七块板拼出小动物和房子"),
                        new Game("com.jack.tvroll", ".RollActivity", "滚滚球闯关", "推箱子、踩开关，让小球滚到饼干那里"),
                        new Game("com.jack.tvice", ".IceActivity", "冰上滑滑", "小企鹅一滑到底，想好路线吃到鱼"),
                        new Game("com.jack.tvpattern", ".PatternActivity", "找规律", "看看下一个应该是什么"),
                        new Game("com.jack.tvwho", ".WhoActivity", "小动物住哪里", "看线索推理，帮小动物找到家"),
                        new Game("com.jack.tvoneline", ".OneLineActivity", "一笔画", "一笔画完所有线，不能走回头路"),
                        new Game("com.jack.tvrobot", ".RobotActivity", "小机器人编程", "排好指令，让小机器人走到终点"),
                        new Game("com.jack.tvsudoku", ".SudokuActivity", "数独", "每行每列每宫都不重复"),
                        new Game("com.jack.tvhanoi", ".HanoiActivity", "搬塔游戏", "把甜甜圈从左边搬到右边，大的不能压小的"),
                        new Game("com.jack.tvlight", ".LightActivity", "反射光线", "转动镜子，让光照到所有水晶"),
                },
                {
                        new Game("com.jack.tvludo", ".LudoActivity", "飞行棋", "掷骰子起飞，先让飞机都回家"),
                        new Game("com.jack.tvgomoku", ".GomokuActivity", "五子棋", "五颗连成一线就赢，可以和电脑下"),
                        new Game("com.jack.tvreversi", ".ReversiActivity", "黑白棋", "夹住对方的棋子就能翻过来"),
                        new Game("com.jack.tvxiangqi", ".XiangqiActivity", "中国象棋", "和电脑下象棋，可以悔棋"),
                },
                {
                        new Game("com.jack.tvpet", ".PetActivity", "我的小宠物", "照顾小宠物，喂饭、洗澡、陪它玩"),
                        new Game("com.jack.tvaquarium", ".AquariumActivity", "梦幻水族箱", "养鱼、种水草，布置水族箱"),
                        new Game("com.jack.tvbakery", ".BakeryActivity", "蛋糕小屋", "一步步做出漂亮的蛋糕"),
                        new Game("com.jack.tvcafe", ".CafeActivity", "小小餐厅", "按小动物点的菜做好端上去"),
                        new Game("com.jack.tvfarm", ".FarmActivity", "开心小农场", "种菜、收菜、养小鸡"),
                },
                {
                        new Game("com.jack.tvshapes", ".ShapesActivity", "形状颜色", "把形状放进对的洞里"),
                        new Game("com.jack.tvcount", ".CountActivity", "数一数", "数一数有几个，比一比谁多"),
                        new Game("com.jack.tvcompare", ".CompareActivity", "比一比", "比大小、长短、多少、轻重"),
                        new Game("com.jack.tvanimal", ".AnimalActivity", "动物朋友", "送小动物回家，猜猜谁的影子"),
                        new Game("com.jack.tvvehicle", ".VehicleActivity", "交通工具", "认识陆海空的各种车船飞机"),
                        new Game("com.jack.tvbody", ".BodyActivity", "认识身体", "认识五官和身体，养成好习惯"),
                        new Game("com.jack.tvdiff", ".DiffActivity", "找不同", "两幅画有哪里不一样？"),
                        new Game("com.jack.tvjigsaw", ".JigsawActivity", "拼拼图", "把碎片拼成完整的图画"),
                        new Game("com.jack.tvseason", ".SeasonActivity", "四季天气", "春夏秋冬，晴雨雪风，今天穿什么"),
                        new Game("com.jack.tvsafe", ".SafeActivity", "安全小卫士", "红绿灯、过马路，做安全小卫士"),
                        new Game("com.jack.tvabc", ".AbcActivity", "字母乐园", "认识 26 个英文字母"),
                        new Game("com.jack.tvhanzi", ".HanziActivity", "认字卡片", "看图认汉字"),
                        new Game("com.jack.tvmeasure", ".MeasureActivity", "量词和反义词", "一只猫、一条鱼，找朋友配对"),
                        new Game("com.jack.tvnote", ".NoteActivity", "认识音符", "do re mi，在钢琴上弹出来"),
                        new Game("com.jack.tvword", ".WordActivity", "单词乐园", "戳破气球，认识英语单词"),
                        new Game("com.jack.tvflag", ".FlagActivity", "认识国旗", "升起国旗，认识世界各国"),
                        new Game("com.jack.tvspace", ".SpaceActivity", "太阳系", "驾驶小火箭，拜访八大行星"),
                        new Game("com.jack.tvten", ".TenActivity", "凑十和加减", "用跷跷板凑十，学加减法"),
                        new Game("com.jack.tvclock", ".ClockActivity", "认识时钟", "转动指针，学会看时间"),
                        new Game("com.jack.tvcalendar", ".CalendarActivity", "日历星期", "认星期、月份，翻日历找日子"),
                        new Game("com.jack.tvcoin", ".CoinActivity", "认识钱币", "认钱、换钱、凑钱、找零"),
                        new Game("com.jack.tvpinyin", ".PinyinActivity", "拼音拼读", "把声母和韵母挂在一起，拼出读音"),
                        new Game("com.jack.tvstroke", ".StrokeActivity", "笔画笔顺", "按笔顺一笔一笔写出汉字"),
                        new Game("com.jack.tvmath", ".MathActivity", "口算小达人", "做加减乘除，坐上小火箭"),
                        new Game("com.jack.tvtimes", ".TimesActivity", "乘法口诀", "分果子学乘法，背熟口诀"),
                        new Game("com.jack.tvpoem", ".PoemActivity", "古诗填空", "接住飘来的字云，补全古诗"),
                        new Game("com.jack.tvidiom", ".IdiomActivity", "成语小课堂", "看图拼成语，听成语故事"),
                },
                {
                        new Game("com.jack.tvfirework", ".FireworkActivity", "放烟花", "在夜空里放出各种形状的烟花"),
                        new Game("com.jack.tvdrum", ".DrumActivity", "架子鼓", "咚咚锵，敲出自己的节奏"),
                        new Game("com.jack.tvpiano", ".PianoActivity", "小小钢琴", "自由弹，或者跟着亮起来的琴键学儿歌"),
                        new Game("com.jack.tvdressup", ".DressUpActivity", "小熊换装", "给小熊挑衣服、帽子和眼镜"),
                        new Game("com.jack.tvroom", ".RoomActivity", "我的小房间", "摆家具，布置自己的小房间"),
                },
        };

        // ------------------------------------------------------------ 左侧菜单
        private static final int REC = 0, CAT = 1, PHONE = 2, SET = 3, FAV = 4, NEW = 5;
        // 新游戏：刚上架（或从 archive 恢复）的游戏，按这里的顺序列在「🆕 新游戏」里，卡片左上角贴「新」。
        // 每个玩过一次就不再标「新」（prefs 的 seen_new 记着）；全都玩过以后这一栏自动收起。以后上新就往这里加。
        private static final String[] NEW_PKGS = {
                "com.jack.tvice", "com.jack.tvpattern", "com.jack.tvwho", "com.jack.tvcompare", "com.jack.tvmeasure", "com.jack.tvmonster"};

        static final class Menu {
            final int kind, row;
            final String name;
            Game[] games = new Game[0];
            int idx;                 // 网格里焦点在第几个（每一项各记各的）
            float scroll, scrollT;   // 网格纵向滚动（缓动跟随）
            float k = 1;             // 菜单项缩放
            Menu(int kind, int row, String name) { this.kind = kind; this.row = row; this.name = name; }
            String key() { return kind == CAT ? "cat" + row : kind == REC ? "rec" : kind == FAV ? "fav" : kind == NEW ? "new" : kind == PHONE ? "phone" : "set"; }
            boolean grid() { return kind == REC || kind == CAT || kind == FAV || kind == NEW; }
        }

        private final java.util.ArrayList<Menu> menus = new java.util.ArrayList<>();
        private int menuSel;
        private boolean menuFocus;   // true：焦点在左侧菜单；false：在右边内容（网格 / 设置列表）
        private float switchT;       // 切换菜单项的时刻：右边内容淡入
        private boolean popMode;     // 刚打开 / 回到盒子：卡片一张接一张弹出来

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private Sfx sfx = new Sfx();
        // 家长设置：年级、宝宝模式、画面风格、休息提醒（关 / 15 / 20 / 30 分钟）、软件更新
        private static final int[] REST_MIN = {0, 15, 20, 30};
        private static final int ROW_GRADE = 0, ROW_BABY = 1, ROW_STYLE = 2, ROW_REST = 3, ROW_UPDATE = 4, ROWS = 5;
        private boolean baby;
        /** 画面风格：false = 手绘插画（有手绘素材的游戏用插画），true = 简笔卡通（全部用原来的代码画法）。 */
        private boolean classic;
        private int restIdx, grade = -1, setSel;
        private final float[] setK = {1, 1, 1, 1, 1}, setPop = new float[ROWS];
        private float babyK;
        // 手机手柄二维码卡片
        private boolean phoneCard;
        private float phoneT;
        private String phoneUrl = "";
        private boolean[][] phoneQr;
        // 我的收藏：包名，新收藏的在前（存在 prefs 的 favs 里，逗号分隔）
        private final java.util.ArrayList<String> favs = new java.util.ArrayList<>();
        private final java.util.HashMap<String, Float> favPop = new java.util.HashMap<>();   // 心形弹一下的进度 1→0
        // 新游戏里已经玩过的（包名，存在 prefs 的 seen_new 里，逗号分隔）
        private final java.util.HashSet<String> seenNew = new java.util.HashSet<>();
        private String toast;
        private float toastT = -9;
        private boolean okHeld, okLong;   // 网格里按着 OK：长按半秒收藏，短按松开进游戏
        private long okDownAt;
        private float time, pressT = -1;   // pressT >= 0：正在“按下去”准备打开游戏
        boolean hidden;
        private boolean frameScheduled;
        private long lastFrame;
        private Shader bg, side, fade;
        private int bgW = -1, bgH = -1;

        HubView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hub", Context.MODE_PRIVATE);
            baby = prefs.getBoolean("baby", false);
            classic = prefs.getBoolean("classic", false);
            Emo.init(context, !classic);   // 手绘 emoji，跟着画面风格
            babyK = baby ? 1 : 0;
            restIdx = Math.max(0, Math.min(REST_MIN.length - 1, prefs.getInt("rest", 2)));
            grade = Math.max(-1, Math.min(GRADES.length - 1, prefs.getInt("grade", -1)));
            for (String f : prefs.getString("favs", "").split(",")) if (!f.isEmpty() && !favs.contains(f)) favs.add(f);
            for (String f : prefs.getString("seen_new", "").split(",")) if (!f.isEmpty()) seenNew.add(f);
            text.setTypeface(font(context));
            setFocusable(true);
            loadBanners();
            Menu m = menus.get(menuSel);
            m.idx = Math.max(0, Math.min(m.games.length - 1, prefs.getInt("idx", 0)));
            menuFocus = !m.grid() || m.games.length == 0;
            popMode = true;
        }

        private void loadBanners() {
            PackageManager pm = getContext().getPackageManager();
            String me = getContext().getPackageName();
            for (Game[] r : ALL)
                for (Game g : r) {
                    // 合集版（build-bundle.sh 打的包）：游戏和封面都在本 APK 里，封面叫 banner_<游戏目录名>；
                    // 有手绘封面的游戏另带一张简笔版 bannerc_<游戏目录名>，画面风格选简笔时用它
                    String id = g.pkg.substring(g.pkg.lastIndexOf('.') + 1);
                    int rid = getResources().getIdentifier("banner_" + id, "drawable", me);
                    if (rid != 0) {
                        int cid = classic ? getResources().getIdentifier("bannerc_" + id, "drawable", me) : 0;
                        g.installed = true; g.inside = true;
                        g.banner = getResources().getDrawable(cid != 0 ? cid : rid);
                        continue;
                    }
                    g.inside = false;
                    try {
                        pm.getApplicationInfo(g.pkg, 0);
                        g.installed = true;
                        Drawable d = pm.getApplicationBanner(g.pkg);
                        g.banner = d != null ? d : pm.getApplicationIcon(g.pkg);
                    } catch (PackageManager.NameNotFoundException e) {
                        g.installed = false;
                        g.banner = null;
                    }
                }
            rebuild();
        }

        /**
         * 重新生成菜单：为你推荐（适合当前年级、去重）、各分类（只放装了的，一个都没装就不出现）、手机手柄、家长设置。
         * 尽量保住当前选中的菜单项和每一项里的焦点位置。
         */
        private void rebuild() {
            String cur = menus.isEmpty() ? prefs.getString("menu", "rec") : menus.get(menuSel).key();
            java.util.HashMap<String, Integer> keep = new java.util.HashMap<>();
            for (Menu m : menus) keep.put(m.key(), m.idx);
            menus.clear();
            Menu rec = new Menu(REC, -1, "⭐ 为你推荐");
            java.util.LinkedHashMap<String, Game> seen = new java.util.LinkedHashMap<>();
            for (Game[] r : ALL) for (Game g : r) if (g.installed && g.fits(grade) && !seen.containsKey(g.pkg)) seen.put(g.pkg, g);
            rec.games = seen.values().toArray(new Game[0]);
            menus.add(rec);
            java.util.ArrayList<Game> fg = new java.util.ArrayList<>();
            for (String pkg : favs) {
                Game g = findGame(pkg);
                if (g != null && g.installed) fg.add(g);
            }
            if (!fg.isEmpty()) {   // 一个都没收藏就不显示
                Menu fav = new Menu(FAV, -1, "❤️ 我的收藏");
                fav.games = fg.toArray(new Game[0]);
                menus.add(fav);
            }
            java.util.ArrayList<Game> ng = new java.util.ArrayList<>();
            boolean unplayed = false;
            for (String pkg : NEW_PKGS) {
                Game g = findGame(pkg);
                if (g != null && g.installed) { ng.add(g); if (!seenNew.contains(pkg)) unplayed = true; }
            }
            if (unplayed) {   // 还有没玩过的才显示；列表里放全部新游戏，玩过的也留着方便再找
                Menu nm = new Menu(NEW, -1, "🆕 新游戏");
                nm.games = ng.toArray(new Game[0]);
                menus.add(nm);
            }
            for (int r = 0; r < ROW_NAMES.length; r++) {
                java.util.ArrayList<Game> gs = new java.util.ArrayList<>();
                for (Game g : ALL[r]) if (g.installed) gs.add(g);
                if (gs.isEmpty()) continue;
                Menu m = new Menu(CAT, r, ROW_NAMES[r].replace("  ", " "));
                m.games = gs.toArray(new Game[0]);
                menus.add(m);
            }
            menus.add(new Menu(PHONE, -1, "📱 手机手柄"));
            menus.add(new Menu(SET, -1, "⚙️ 家长设置"));
            menuSel = 0;
            for (int i = 0; i < menus.size(); i++) {
                Menu m = menus.get(i);
                if (m.key().equals(cur)) menuSel = i;
                Integer v = keep.get(m.key());
                m.idx = Math.max(0, Math.min(m.games.length - 1, v != null ? v : 0));
            }
        }

        private Game findGame(String pkg) {
            for (Game[] r : ALL) for (Game g : r) if (g.pkg.equals(pkg)) return g;
            return null;
        }

        private boolean hasFav() { return menus.size() > 1 && menus.get(1).kind == FAV; }

        /** 还没玩过的新游戏：卡片上贴「新」。 */
        private boolean isNew(Game g) {
            if (seenNew.contains(g.pkg)) return false;
            for (String p : NEW_PKGS) if (p.equals(g.pkg)) return true;
            return false;
        }

        /** 菜单最上面那几项（推荐、收藏、新游戏）有几个，分隔线画在它们下面。 */
        private int topCount() {
            int n = 0;
            for (Menu m : menus) if (m.kind == REC || m.kind == FAV || m.kind == NEW) n++;
            return n;
        }

        /** 菜单项的间距：项多了就收紧一点，免得分类最后一项压到手机手柄上。 */
        private float menuStep() {
            int n = menus.size() - 2;   // 去掉手机手柄和家长设置
            float avail = (H - 30 - MH * 2 - 4 - 12) - 112 - 21 - MH;
            return n > 1 ? Math.min(MH + 4, avail / (n - 1)) : MH + 4;
        }

        /** 收藏 / 取消收藏网格里选中的游戏。 */
        private void toggleFav() {
            Menu m = menus.get(menuSel);
            if (m.games.length == 0) return;
            Game g = m.games[m.idx];
            if (!g.installed) { sound(Sfx.BUMP); return; }
            boolean add = !favs.contains(g.pkg);
            if (add) favs.add(0, g.pkg); else favs.remove(g.pkg);
            StringBuilder sb = new StringBuilder();
            for (String f : favs) { if (sb.length() > 0) sb.append(','); sb.append(f); }
            prefs.edit().putString("favs", sb.toString()).apply();
            favPop.put(g.pkg, 1f);
            toast = add ? "已加入我的收藏 ❤️" : "已取消收藏";
            toastT = time;
            sound(add ? Sfx.OPEN : Sfx.MOVE);
            boolean inFav = m.kind == FAV;
            int idx = m.idx;
            rebuild();
            if (inFav) {   // 在收藏页里取消：卡片消失，焦点留在旁边；全取消了回到左侧菜单的为你推荐
                if (hasFav()) {
                    menuSel = 1;
                    Menu f = menus.get(1);
                    f.idx = Math.max(0, Math.min(f.games.length - 1, idx));
                } else {
                    menuSel = 0;
                    menuFocus = true;
                    switchT = time;
                }
            }
            savePos();
        }

        /** 网格里 OK 按下：先记下来，松开时才进游戏；按住约半秒是收藏。 */
        boolean gridOkDown(int k, KeyEvent e) {
            if (!isOk(k) || phoneCard) return false;
            if (pressT >= 0) return true;
            Menu m = menus.get(menuSel);
            if (menuFocus || !m.grid()) return false;
            if (e.getRepeatCount() == 0) { okHeld = true; okLong = false; okDownAt = e.getDownTime(); }
            else if (okHeld && !okLong && e.isLongPress()) { okLong = true; toggleFav(); kick(); }   // 系统按住约半秒发的长按
            return true;
        }

        boolean gridOkUp(int k, KeyEvent e) {
            if (!isOk(k) || !okHeld) return false;
            okHeld = false;
            // 遥控器不发重复按键时，看按下到松开的时间（用事件自带的时间戳，界面卡一下也不会误判）
            if (!okLong && e.getEventTime() - okDownAt >= 500) { okLong = true; toggleFav(); kick(); }
            if (!okLong && pressT < 0) {
                Menu m = menus.get(menuSel);
                if (!menuFocus && m.grid()) { gridKey(k, true, m); savePos(); kick(); }
            }
            return true;
        }

        /** 遥控器菜单键：网格里直接收藏 / 取消。 */
        boolean menuKey() {
            Menu m = menus.get(menuSel);
            if (pressT >= 0 || menuFocus || !m.grid()) return false;
            toggleFav();
            kick();
            return true;
        }

        void onReturn() {
            hidden = false;
            pressT = -1;
            loadBanners();
            time = 0;   // 每次回来都重新播放出场动画
            switchT = 0;
            toastT = -9;   // time 归零了，离开前的提示别再弹一次
            popMode = true;
            for (Game[] r : ALL) for (Game g : r) g.k = 1;
            lastFrame = 0;
            kick();
        }

        private void savePos() {
            Menu m = menus.get(menuSel);
            prefs.edit().putString("menu", m.key()).putInt("idx", m.idx).apply();
        }

        // ------------------------------------------------------------ 按键

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean key(int k, int repeat) {
            if (pressT >= 0) return true;
            boolean ok = isOk(k);
            if (!ok && k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN
                    && k != KeyEvent.KEYCODE_DPAD_LEFT && k != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (ok && repeat > 0) return true;
            Menu m = menus.get(menuSel);
            if (menuFocus) menuKey(k, ok, m);
            else if (m.kind == SET) setKey(k, ok);
            else gridKey(k, ok, m);
            savePos();
            kick();
            return true;
        }

        private void menuKey(int k, boolean ok, Menu m) {
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                int n = menuSel + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (n < 0 || n >= menus.size()) { sound(Sfx.BUMP); return; }
                menuSel = n;
                switchT = time;      // 右边跟着换：整页淡入
                popMode = false;
                sound(Sfx.ROW);
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT || ok) {
                if (m.kind == PHONE) {
                    if (ok) { phoneCard = true; phoneT = time; sound(Sfx.OPEN); } else sound(Sfx.BUMP);
                } else if (m.kind == SET || m.games.length > 0) {
                    menuFocus = false;
                    sound(Sfx.ROW);
                } else sound(Sfx.BUMP);
            } else sound(Sfx.BUMP);
        }

        private void gridKey(int k, boolean ok, Menu m) {
            int n = m.games.length, i = m.idx;
            if (ok) {
                if (n > 0 && m.games[i].installed) { pressT = 0; sound(Sfx.OPEN); } else sound(Sfx.BUMP);
                return;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (i % COLS == 0) { menuFocus = true; sound(Sfx.ROW); } else { m.idx--; sound(Sfx.MOVE); }
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (i % COLS < COLS - 1 && i + 1 < n) { m.idx++; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (i >= COLS) { m.idx -= COLS; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (i + COLS < n) { m.idx += COLS; sound(Sfx.MOVE); }
                    else if (i / COLS < (n - 1) / COLS) { m.idx = n - 1; sound(Sfx.MOVE); }   // 下一行没那么长：落到最后一张
                    else sound(Sfx.BUMP);
                    break;
            }
        }

        private void setKey(int k, boolean ok) {
            if (ok) {
                if (setSel == ROW_GRADE) {
                    grade = grade + 1 >= GRADES.length ? -1 : grade + 1;
                    prefs.edit().putInt("grade", grade).apply();
                    rebuild();   // 为你推荐跟着变
                } else if (setSel == ROW_BABY) {
                    baby = !baby;
                    prefs.edit().putBoolean("baby", baby).apply();
                } else if (setSel == ROW_STYLE) {
                    classic = !classic;
                    prefs.edit().putBoolean("classic", classic).apply();
                    loadBanners();   // 封面跟着换
                    Emo.init(getContext(), !classic);
                } else if (setSel == ROW_UPDATE) {   // 软件更新：下好了就装，否则马上再查一次
                    if (Updater.state == Updater.READY || Updater.state == Updater.NO_INSTALLER) Updater.install((Activity) getContext());
                    else if (Updater.state != Updater.CHECKING) Updater.check(getContext(), true);
                } else {
                    restIdx = (restIdx + 1) % REST_MIN.length;
                    prefs.edit().putInt("rest", restIdx).apply();
                }
                setPop[setSel] = 1;
                sound(Sfx.OPEN);
                return;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (setSel > 0) { setSel--; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (setSel < ROWS - 1) { setSel++; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    menuFocus = true; sound(Sfx.ROW);
                    break;
                default:
                    sound(Sfx.BUMP);
            }
        }

        /** 返回键：焦点在右边时先回到左侧菜单；已经在菜单上就交给 Activity 退出。 */
        boolean back() {
            if (pressT >= 0) return true;
            if (!menuFocus) { menuFocus = true; sound(Sfx.ROW); kick(); return true; }
            return false;
        }

        void phoneChanged() { kick(); }
        void updateChanged() { kick(); }

        boolean phoneCardOpen() { return phoneCard; }

        void closePhoneCard() { phoneCard = false; sound(Sfx.ROW); kick(); }

        private void launch(Game g) {
            if (isNew(g)) {   // 玩过一次就不再标「新」；回到盒子时 rebuild，全都玩过「新游戏」这一栏就收起
                seenNew.add(g.pkg);
                StringBuilder sb = new StringBuilder();
                for (String f : seenNew) { if (sb.length() > 0) sb.append(','); sb.append(f); }
                prefs.edit().putString("seen_new", sb.toString()).apply();
            }
            try {
                Intent i = new Intent(Intent.ACTION_MAIN);
                if (g.inside) {
                    // 合集版：游戏在同一个 APK 里，直接开（不能用 CLEAR_TASK，否则会把盒子自己也关掉）
                    i.setClassName(getContext().getPackageName(), g.pkg + g.cls);
                } else {
                    i.setClassName(g.pkg, g.pkg + g.cls);
                    // 每次都重新启动游戏，保证宝宝模式、休息提醒这些设置生效
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                }
                i.putExtra("kid_baby", baby);
                i.putExtra("kid_art", !classic);
                long lim = REST_MIN[restIdx] * 60000L;
                if (lim > 0) {
                    // 连续玩的计时：距离上次从盒子开游戏超过 30 分钟，就当重新开始玩
                    long now = SystemClock.elapsedRealtime();
                    long start = prefs.getLong("sess", 0), last = prefs.getLong("last", 0);
                    if (start <= 0 || start > now || now - last > 30 * 60000L) start = now;
                    prefs.edit().putLong("sess", start).putLong("last", now).apply();
                    i.putExtra("kid_rest_at", start + lim);
                    i.putExtra("kid_rest_ms", lim);
                }
                getContext().startActivity(i);
            } catch (Exception e) {
                pressT = -1;
                sound(Sfx.BUMP);
            }
        }


        private void sound(int id) { if (sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 动画

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            time += dt;
            float f = Math.min(1, dt * 12);   // 放大缩小都是缓出
            for (int i = 0; i < menus.size(); i++) {
                Menu m = menus.get(i);
                m.k += ((menuFocus && i == menuSel ? 1.04f : 1f) - m.k) * f;
            }
            Menu m = menus.get(menuSel);
            if (m.grid()) {
                // 焦点那一行保持在可视区里
                float rowY = (m.idx / COLS) * PITCH, view = GRID_BOTTOM - GY;
                if (rowY - m.scrollT < 0) m.scrollT = rowY;
                if (rowY + PITCH - m.scrollT > view) m.scrollT = rowY + PITCH - view;
                m.scroll += (m.scrollT - m.scroll) * Math.min(1, dt * 9);
                for (int i = 0; i < m.games.length; i++) {
                    Game g = m.games[i];
                    g.k += ((!menuFocus && i == m.idx ? 1.10f : 1f) - g.k) * f;
                }
            }
            for (int i = 0; i < setK.length; i++) {
                setK[i] += ((!menuFocus && m.kind == SET && i == setSel ? 1.02f : 1f) - setK[i]) * f;
                setPop[i] = Math.max(0, setPop[i] - dt * 3.5f);
            }
            babyK += ((baby ? 1 : 0) - babyK) * Math.min(1, dt * 14);
            if (!favPop.isEmpty()) {
                java.util.Iterator<java.util.Map.Entry<String, Float>> it = favPop.entrySet().iterator();
                while (it.hasNext()) {
                    java.util.Map.Entry<String, Float> en = it.next();
                    float v = en.getValue() - dt * 2.5f;
                    if (v <= 0) it.remove(); else en.setValue(v);
                }
            }
            if (pressT >= 0) {
                pressT += dt;
                if (pressT >= 0.32f && pressT - dt < 0.32f && m.grid() && m.games.length > 0) launch(m.games[m.idx]);
            }
            invalidate();
            kick();   // 时钟冒号一直在缓慢明暗：界面显示时一直刷新；切走就停
        }

        // ------------------------------------------------------------ 绘制

        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float clamp01(float v) { return Math.max(0, Math.min(1, v)); }

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        // 颜色（苹果风格的深色层级）
        private static final int TEXT = Color.rgb(245, 245, 247);
        private static int sec(float a) { return Color.argb((int) (158 * a), 235, 235, 245); }   // 次级文字 62%
        private static int ter(float a) { return Color.argb((int) (92 * a), 235, 235, 245); }    // 三级文字 36%
        private static int white(float a) { return Color.argb((int) (255 * a), 255, 255, 255); }
        private static int alpha(int c, float a) { return (c & 0x00FFFFFF) | ((int) (Color.alpha(c) * a) << 24); }

        // 布局（逻辑坐标 1600×900）
        private static final float SIDE = 320, MX = 24, MW = 272, MH = 50;
        private static final int COLS = 4;
        private static final float GX = 360, GY = 178, CW = 276, CH = 155, GAP = 34, PITCH = CH + 72, GRID_BOTTOM = 815;

        private float menuY(int i) {
            Menu m = menus.get(i);
            if (m.kind == SET) return H - 30 - MH;
            if (m.kind == PHONE) return H - 30 - MH * 2 - 4;
            int top = topCount();   // 推荐、收藏、新游戏在上面；分类在下面，中间隔一条分隔线
            float step = menuStep();
            return i < top ? 112 + i * step : 112 + top * step + 21 + (i - top) * step;
        }
        private float cardX(int i) { return GX + (i % COLS) * (CW + GAP); }
        private float cardY(Menu m, int i) { return GY + (i / COLS) * PITCH - m.scroll; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgW != w || bgH != h) {
                bg = new android.graphics.RadialGradient(X(1200), Y(90), 1300 * s,
                        new int[]{Color.rgb(42, 35, 80), Color.rgb(18, 18, 38), Color.rgb(8, 8, 15)}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
                side = new LinearGradient(0, 0, 0, h, Color.rgb(28, 28, 42), Color.rgb(17, 17, 27), Shader.TileMode.CLAMP);
                fade = new LinearGradient(0, Y(740), 0, Y(836), Color.argb(0, 9, 9, 18), Color.argb(235, 9, 9, 18), Shader.TileMode.CLAMP);
                bgW = w; bgH = h;
            }
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // 背景上慢慢飘的淡圆点
            for (int i = 0; i < 14; i++) {
                float px = 340 + (i * 263 % 1260) + (float) Math.sin(time * 0.3 + i) * 30;
                float py = (i * 149 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 25;
                paint.setColor(Color.argb(10, 255, 255, 255));
                c.drawCircle(X(px), Y(py), (20 + i % 5 * 14) * s, paint);
            }

            float head = easeOutCubic(Math.min(1, time / 0.5f));
            Menu m = menus.get(menuSel);
            float ca = popMode ? head : easeOutCubic(clamp01((time - switchT) / 0.25f));   // 右边内容淡入
            float dy = popMode ? 0 : (1 - ca) * 24;

            drawHeader(c, m, ca, dy);
            if (m.grid()) drawGrid(c, m, ca, dy);
            else if (m.kind == SET) drawSettings(c, ca, dy);
            else drawPhoneInfo(c, ca, dy);

            // 底部渐隐 + 焦点游戏的介绍
            paint.setShader(fade);
            c.drawRect(X(SIDE), Y(740), w, h, paint);
            paint.setShader(null);
            if (!menuFocus && m.grid() && m.games.length > 0) {
                Game g = m.games[m.idx];
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(28 * s);
                String line = g.installed ? g.desc : "这个游戏还没装";
                float tw = text.measureText(line) / s;   // 太长就缩小字号
                if (tw > 1180) text.setTextSize(Math.max(22, 28 * 1180 / tw) * s);
                text.setColor(white(0.92f * head));
                Emo.text(c, line, X(GX), Y(870), text);
            }

            drawMenu(c, head);
            drawClock(c, head);

            drawToast(c);
            if (phoneCard) drawPhoneCard(c, w, h);

            if (pressT >= 0) {   // 打开游戏：屏幕渐暗
                float t = Math.min(1, pressT / 0.32f);
                paint.setColor(Color.argb((int) (255 * t * t), 10, 10, 30));
                c.drawRect(0, 0, w, h, paint);
            }
        }

        /** 右边的大标题和副标题。 */
        private void drawHeader(Canvas c, Menu m, float a, float dy) {
            String title, sub = null;
            if (m.kind == REC) {
                title = "为你推荐";
                sub = grade >= 0 ? "适合" + GRADES[grade] + "的 " + m.games.length + " 个游戏" : "还没选年级 · 去家长设置选一下";
            } else if (m.kind == FAV) {
                title = "我的收藏";
                sub = m.games.length + " 个游戏 · 长按 OK 或按菜单键可以取消收藏";
            } else if (m.kind == NEW) {
                title = "新游戏";
                int left = 0;
                for (Game g : m.games) if (isNew(g)) left++;
                sub = left + " 个还没玩过 · 每个都玩过一次，这一栏就收起来";
            } else if (m.kind == CAT) {
                title = m.name.substring(m.name.indexOf(' ') + 1);
                sub = m.games.length + " 个游戏 · " + ROW_SUBS[m.row];
            } else if (m.kind == PHONE) {
                title = "手机手柄";
                sub = "手机当手柄，不用装 App";
            } else title = "家长设置";
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(44 * s);
            text.setColor(white(a));
            Emo.text(c, title, X(GX), Y(94 + dy), text);
            if (m.kind == REC && grade >= 0) {   // 标题旁的年级小标签
                float tx = GX + text.measureText(title) / s + 18;
                text.setTextSize(20 * s);
                String tag = "🎒 " + GRADES[grade];
                float tw = text.measureText(tag) / s + 28;
                paint.setColor(Color.argb((int) (26 * a), 255, 255, 255));
                rect.set(X(tx), Y(66 + dy), X(tx + tw), Y(98 + dy));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                text.setColor(sec(a));
                Emo.text(c, tag, X(tx + 14), Y(89 + dy), text);
            }
            if (sub != null) {
                text.setTextSize(24 * s);
                text.setColor(sec(a));
                Emo.text(c, sub, X(GX), Y(136 + dy), text);
            }
        }

        private void drawGrid(Canvas c, Menu m, float ca, float dy) {
            c.save();
            c.clipRect(X(SIDE + 8), Y(152), getWidth(), Y(836));   // 下面留给介绍文字
            int sel = menuFocus ? -1 : m.idx;
            for (int i = 0; i < m.games.length; i++) {
                if (i == sel) continue;   // 焦点卡片最后画，压在邻居上面
                drawCard(c, m, i, false, ca, dy);
            }
            if (sel >= 0 && sel < m.games.length) drawCard(c, m, sel, true, ca, dy);
            c.restore();
        }

        private void drawCard(Canvas c, Menu m, int i, boolean focus, float ca, float dy) {
            Game g = m.games[i];
            float x = cardX(i), y = cardY(m, i) + dy;
            float a = ca;
            if (popMode) {   // 一张接一张弹出来
                float t = clamp01((time - 0.035f * Math.min(i, 11)) / 0.45f);
                if (t <= 0) return;
                y += (1 - easeOutBack(t)) * 80;
                a = Math.min(1, t * 2);
            }
            if (y > GRID_BOTTOM + 80 || y + CH + 40 < 140) return;   // 屏幕外的不画
            float k = g.k;
            if (focus && pressT >= 0) {   // 按下去：先缩一下再弹大
                float p = Math.min(1, pressT / 0.32f);
                k *= p < 0.35f ? 1 - 0.1f * (p / 0.35f) : 0.9f + 0.35f * easeOutCubic((p - 0.35f) / 0.65f);
            }
            float cx = x + CW / 2, cy = y + CH / 2;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            // 影子
            paint.setColor(Color.argb((int) ((focus ? 150 : 70) * a), 0, 0, 0));
            rect.set(X(x + 4), Y(y + (focus ? 14 : 8)), X(x + CW + 4), Y(y + CH + (focus ? 18 : 10)));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            // 横幅图
            c.save();
            rect.set(X(x), Y(y), X(x + CW), Y(y + CH));
            clip.reset();
            clip.addRoundRect(rect, 16 * s, 16 * s, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            if (g.banner != null) {
                g.banner.setBounds((int) X(x), (int) Y(y), (int) X(x + CW), (int) Y(y + CH));
                g.banner.setAlpha((int) (255 * a));
                g.banner.draw(c);
            } else {
                paint.setColor(Color.argb((int) (40 * a), 255, 255, 255));
                c.drawRect(rect, paint);
            }
            c.restore();
            if (focus) {   // 焦点：白边
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * s);
                paint.setColor(white(a));
                rect.set(X(x), Y(y), X(x + CW), Y(y + CH));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            Float fp = favPop.get(g.pkg);
            boolean fav = favs.contains(g.pkg);
            if (fav || fp != null) {   // 收藏：右上角小红心，收藏 / 取消时弹一下
                float p = fp == null ? 0 : fp;
                float hk = fav ? 1 + 0.6f * (float) Math.sin(p * Math.PI) : p;   // 取消时缩没
                if (hk > 0.01f) drawHeart(c, x + CW - 24, y + 24, 15 * hk, a);
            }
            if (isNew(g)) drawNewTag(c, x + 12, y + 12, a);
            // 名字
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize((focus ? 25 : 23) * s);
            text.setColor(focus ? white(a) : Color.argb((int) (205 * a), 235, 235, 245));
            Emo.text(c, g.name, X(cx), Y(y + CH + 38), text);
            c.restore();
        }

        /** 卡片左上角的「新」角标：橙红胶囊白字，轻轻呼吸一样放大缩小。(l, t) 是左上角（虚拟坐标）。 */
        private void drawNewTag(Canvas c, float l, float t, float a) {
            float k = 1 + 0.06f * (float) Math.sin(time * 3);
            float w = 52, h = 30, cx = l + w / 2, cy = t + h / 2;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            paint.setColor(Color.argb((int) (90 * a), 0, 0, 0));
            rect.set(X(l + 1), Y(t + 3), X(l + w + 1), Y(t + h + 3));
            c.drawRoundRect(rect, h / 2 * s, h / 2 * s, paint);
            paint.setColor(Color.argb((int) (255 * a), 255, 94, 58));
            rect.set(X(l), Y(t), X(l + w), Y(t + h));
            c.drawRoundRect(rect, h / 2 * s, h / 2 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(19 * s);
            text.setColor(white(a));
            c.drawText("新", X(cx), Y(cy + 7), text);
            c.restore();
        }

        private final android.graphics.Path heart = new android.graphics.Path();

        /** 白底圆片上一颗红心，(cx, cy) 是圆心，r 是圆半径（虚拟坐标）。 */
        private void drawHeart(Canvas c, float cx, float cy, float r, float a) {
            paint.setColor(Color.argb((int) (235 * a), 255, 255, 255));
            c.drawCircle(X(cx), Y(cy), r * s, paint);
            float h = r * 0.62f;
            heart.reset();
            heart.moveTo(X(cx), Y(cy + h));
            heart.cubicTo(X(cx - h * 1.6f), Y(cy - h * 0.1f), X(cx - h * 0.8f), Y(cy - h * 1.3f), X(cx), Y(cy - h * 0.45f));
            heart.cubicTo(X(cx + h * 0.8f), Y(cy - h * 1.3f), X(cx + h * 1.6f), Y(cy - h * 0.1f), X(cx), Y(cy + h));
            heart.close();
            paint.setColor(Color.argb((int) (255 * a), 255, 59, 92));
            c.drawPath(heart, paint);
        }

        /** 底部一行提示，约 1.5 秒后淡出。 */
        private void drawToast(Canvas c) {
            float t = time - toastT;
            if (toast == null || t > 1.8f) return;
            float in = easeOutBack(clamp01(t / 0.3f)), a = t < 1.5f ? 1 : 1 - (t - 1.5f) / 0.3f;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(26 * s);
            float tw = text.measureText(toast) / s + 56, cx = GX + (W - GX) / 2 - 30, cy = 790 + (1 - in) * 40;
            paint.setColor(Color.argb((int) (230 * a), 40, 40, 52));
            rect.set(X(cx - tw / 2), Y(cy - 28), X(cx + tw / 2), Y(cy + 28));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            text.setColor(white(a));
            Emo.text(c, toast, X(cx), Y(cy + 9), text);
        }

        /** 左侧菜单：胶囊项；当前页 = 白 12%，焦点 = 白底黑字 + 放大 + 阴影。 */
        private void drawMenu(Canvas c, float head) {
            paint.setShader(side);
            c.drawRect(0, 0, X(SIDE), getHeight(), paint);
            paint.setShader(null);
            paint.setColor(Color.argb(16, 255, 255, 255));
            c.drawRect(X(SIDE) - Math.max(1, s), 0, X(SIDE), getHeight(), paint);

            c.save();
            c.translate(-40 * s * (1 - head), 0);   // 打开时从左边滑进来
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(40 * s);
            text.setColor(white(head));
            Emo.text(c, "🎮 小游戏", X(38), Y(78), text);
            // 推荐和分类之间的分隔线
            paint.setColor(Color.argb((int) (115 * head), 84, 84, 88));
            int top = topCount();
            float sy = (112 + (top - 1) * menuStep() + MH + menuY(Math.min(top, menus.size() - 1))) / 2;
            c.drawRect(X(36), Y(sy), X(SIDE - 36), Y(sy) + Math.max(1, s), paint);

            for (int i = 0; i < menus.size(); i++) {
                Menu m = menus.get(i);
                float y = menuY(i), cy = y + MH / 2;
                boolean focus = menuFocus && i == menuSel, cur = !menuFocus && i == menuSel;
                c.save();
                c.scale(m.k, m.k, X(MX + MW / 2), Y(cy));
                if (focus) {
                    paint.setColor(Color.argb((int) (110 * head), 0, 0, 0));
                    rect.set(X(MX + 2), Y(y + 8), X(MX + MW + 2), Y(y + MH + 10));
                    c.drawRoundRect(rect, MH / 2 * s, MH / 2 * s, paint);
                }
                if (focus || cur) {
                    paint.setColor(focus ? white(head) : Color.argb((int) (31 * head), 255, 255, 255));
                    rect.set(X(MX), Y(y), X(MX + MW), Y(y + MH));
                    c.drawRoundRect(rect, MH / 2 * s, MH / 2 * s, paint);
                }
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(25 * s);
                text.setColor(focus ? Color.argb((int) (255 * head), 17, 17, 17) : cur ? alpha(TEXT, head) : sec(head));
                Emo.text(c, m.name, X(MX + 20), Y(cy + 9), text);
                // 右侧：数量 / 连上的手机数 / 年级小标签
                String right = null;
                if (m.grid()) right = String.valueOf(m.games.length);
                else if (m.kind == PHONE && PhonePad.clients() > 0) right = PhonePad.clients() + " 台";
                if (m.kind == SET && grade >= 0) {
                    text.setTextSize(19 * s);
                    String tag = GRADES[grade];
                    float tw = text.measureText(tag) / s + 22, rx = MX + MW - 16;
                    paint.setColor(Color.argb((int) (255 * head), 255, 138, 61));
                    rect.set(X(rx - tw), Y(cy - 15), X(rx), Y(cy + 15));
                    c.drawRoundRect(rect, 15 * s, 15 * s, paint);
                    text.setTextAlign(Paint.Align.CENTER);
                    text.setColor(white(head));
                    Emo.text(c, tag, X(rx - tw / 2), Y(cy + 7), text);
                } else if (right != null) {
                    text.setTextAlign(Paint.Align.RIGHT);
                    text.setTextSize(20 * s);
                    text.setColor(focus ? Color.argb((int) (115 * head), 0, 0, 0) : ter(head));
                    Emo.text(c, right, X(MX + MW - 18), Y(cy + 7), text);
                }
                if (m.kind == SET && (Updater.state == Updater.READY || Updater.state == Updater.NO_INSTALLER)) {   // 新版本已下好：家长设置旁边一个小红点
                    float dx = grade >= 0 ? MX + MW - 16 - (measureTag() + 22) - 16 : MX + MW - 26;
                    paint.setColor(Color.argb((int) (255 * head), 255, 69, 58));
                    c.drawCircle(X(dx), Y(cy), 6 * s, paint);
                }
                c.restore();
            }
            c.restore();
        }

        private float measureTag() {
            float old = text.getTextSize();
            text.setTextSize(19 * s);
            float w = text.measureText(GRADES[grade]) / s;
            text.setTextSize(old);
            return w;
        }

        /** 家长设置：iOS 风格分组列表。 */
        private void drawSettings(Canvas c, float a, float dy) {
            float gw = 900;
            text.setTextAlign(Paint.Align.LEFT);
            // 组名
            text.setTextSize(20 * s);
            text.setColor(ter(a));
            Emo.text(c, "孩子", X(GX + 22), Y(196 + dy), text);
            drawGroup(c, 210 + dy, ROW_GRADE, 3, gw, a);
            dy += ROWH;   // 孩子这组多了“画面风格”一行，下面整体往下挪
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(19 * s);
            text.setColor(ter(a));
            Emo.text(c, "“为你推荐”只显示适合这个年级的游戏；分类里照常显示全部游戏。", X(GX + 22), Y(390 + dy), text);
            Emo.text(c, "宝宝模式：游戏更慢、命更多，不会一下就输。画面风格：手绘插画更精致，简笔卡通更简单。", X(GX + 22), Y(418 + dy), text);
            text.setTextSize(20 * s);
            Emo.text(c, "时间", X(GX + 22), Y(486 + dy), text);
            drawGroup(c, 500 + dy, ROW_REST, 1, gw, a);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(19 * s);
            text.setColor(ter(a));
            Emo.text(c, "连续玩到这个时间，游戏会暂停并提醒休息。", X(GX + 22), Y(608 + dy), text);
            text.setTextSize(20 * s);
            Emo.text(c, "软件", X(GX + 22), Y(676 + dy), text);
            drawGroup(c, 690 + dy, ROW_UPDATE, 1, gw, a);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(19 * s);
            text.setColor(ter(a));
            Emo.text(c, "打开盒子时会自动检查新版本并在后台下载好；第一次安装要在系统页面里允许“小游戏”安装应用。", X(GX + 22), Y(798 + dy), text);
        }

        private static final float ROWH = 72;

        private void drawGroup(Canvas c, float y, int first, int count, float gw, float a) {
            paint.setColor(Color.argb((int) (19 * a), 255, 255, 255));
            rect.set(X(GX), Y(y), X(GX + gw), Y(y + count * ROWH));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            Menu m = menus.get(menuSel);
            for (int j = 0; j < count; j++) {
                int r = first + j;
                float ry = y + j * ROWH, cy = ry + ROWH / 2;
                boolean focus = !menuFocus && m.kind == SET && setSel == r;
                boolean prevFocus = !menuFocus && m.kind == SET && setSel == r - 1 && j > 0;
                if (j > 0 && !focus && !prevFocus) {   // 行间分隔线（左边缩进）；焦点行两边不画
                    paint.setColor(Color.argb((int) (115 * a), 84, 84, 88));
                    c.drawRect(X(GX + 26), Y(ry), X(GX + gw), Y(ry) + Math.max(1, s), paint);
                }
                c.save();
                c.scale(setK[r], setK[r], X(GX + gw / 2), Y(cy));
                if (focus) {
                    paint.setColor(Color.argb((int) (110 * a), 0, 0, 0));
                    rect.set(X(GX + 2), Y(ry + 8), X(GX + gw + 2), Y(ry + ROWH + 8));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    paint.setColor(white(a));
                    rect.set(X(GX), Y(ry), X(GX + gw), Y(ry + ROWH));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                }
                String label = r == ROW_GRADE ? "年级" : r == ROW_BABY ? "宝宝模式" : r == ROW_STYLE ? "画面风格" : r == ROW_REST ? "休息提醒" : "软件更新";
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(27 * s);
                text.setColor(focus ? Color.argb((int) (255 * a), 17, 17, 17) : alpha(TEXT, a));
                Emo.text(c, label, X(GX + 26), Y(cy + 10), text);
                float pop = 1 + 0.18f * (float) Math.sin(setPop[r] * Math.PI);   // 改值时弹一下
                if (r == ROW_BABY) {   // iOS 开关
                    float sw = 64, sh = 38, sx = GX + gw - 26 - sw, sy = cy - sh / 2;
                    int on = Color.rgb(48, 209, 88), off = Color.rgb(120, 120, 128);
                    paint.setColor(alpha(lerpColor(off, on, babyK), a * (babyK > 0.5f ? 1 : 0.6f)));
                    rect.set(X(sx), Y(sy), X(sx + sw), Y(sy + sh));
                    c.drawRoundRect(rect, sh / 2 * s, sh / 2 * s, paint);
                    paint.setColor(white(a));
                    c.drawCircle(X(sx + 19 + babyK * 26), Y(cy), 16 * s * pop, paint);
                } else {
                    String v = r == ROW_GRADE ? (grade < 0 ? "全部年级" : GRADES[grade])
                            : r == ROW_STYLE ? (classic ? "简笔卡通" : "手绘插画")
                            : r == ROW_REST ? (REST_MIN[restIdx] == 0 ? "关" : REST_MIN[restIdx] + " 分钟")
                            : updateText();
                    float rx = GX + gw - 26;
                    text.setTextAlign(Paint.Align.RIGHT);
                    text.setColor(focus ? Color.argb((int) (90 * a), 0, 0, 0) : ter(a));
                    Emo.text(c, "›", X(rx), Y(cy + 10), text);
                    float vx = rx - text.measureText("›") / s - 12;
                    c.save();
                    c.scale(pop, pop, X(vx - 40), Y(cy));
                    text.setColor(focus ? Color.argb((int) (140 * a), 0, 0, 0) : sec(a));
                    Emo.text(c, v, X(vx), Y(cy + 10), text);
                    c.restore();
                }
                c.restore();
            }
        }

        /** 软件更新那一行右边的字。 */
        private String updateText() {
            int cur = Updater.currentBuild(getContext());
            switch (Updater.state) {
                case Updater.READY: return "有新版本 " + Updater.newBuild + " · 按 OK 安装";
                case Updater.LATEST: return "当前版本 " + cur + " · 已是最新";
                case Updater.CHECKING: return "正在检查…";
                case Updater.FAILED: return "检查失败 · 按 OK 重试";
                case Updater.NO_INSTALLER: return "有新版本 " + Updater.newBuild + " · 无法打开安装界面";
                default: return "当前版本 " + cur;
            }
        }

        private static int lerpColor(int a, int b, float t) {
            t = clamp01(t);
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        /** 菜单停在“手机手柄”上时右边的说明；按 OK 弹出二维码卡片。 */
        private void drawPhoneInfo(Canvas c, float a, float dy) {
            paint.setColor(Color.argb((int) (19 * a), 255, 255, 255));
            rect.set(X(GX), Y(190 + dy), X(GX + 900), Y(470 + dy));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(28 * s);
            String[] lines = {"1   手机连上和电视一样的 Wi-Fi", "2   按 OK 显示二维码，用手机浏览器扫一扫", "3   手机就变成手柄；双人游戏时第二台手机是 2P"};
            for (int i = 0; i < lines.length; i++) {
                text.setColor(alpha(TEXT, a));
                Emo.text(c, lines[i], X(GX + 30), Y(256 + i * 76 + dy), text);
            }
            int n = PhonePad.clients();
            text.setTextSize(24 * s);
            text.setColor(n > 0 ? Color.argb((int) (255 * a), 48, 209, 88) : sec(a));
            Emo.text(c, n > 0 ? "✅ 已连接 " + n + " 台手机" : "按 OK 显示二维码", X(GX + 22), Y(520 + dy), text);
        }

        private final java.util.Calendar cal = java.util.Calendar.getInstance();
        private static final String[] WEEK = {"日", "一", "二", "三", "四", "五", "六"};

        /** 右上角的时钟：大字时:分（冒号缓缓明暗），左边小字日期和星期。 */
        private void drawClock(Canvas c, float head) {
            long now = System.currentTimeMillis();
            cal.setTimeInMillis(now);
            String hh = String.format(java.util.Locale.US, "%d", cal.get(java.util.Calendar.HOUR_OF_DAY));
            String mm = String.format(java.util.Locale.US, "%02d", cal.get(java.util.Calendar.MINUTE));
            String date = (cal.get(java.util.Calendar.MONTH) + 1) + "月" + cal.get(java.util.Calendar.DAY_OF_MONTH) + "日 周"
                    + WEEK[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1];
            float ms = now % 1000;
            float colon = 0.35f + 0.65f * (float) Math.pow(Math.cos(ms / 1000.0 * Math.PI), 2);

            float y = Y(92 - 20 * (1 - head));
            float right = X(W - 40);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTextSize(42 * s);
            int a = (int) (240 * head);
            text.setColor(Color.argb(a, 255, 255, 255));
            Emo.text(c, mm, right, y, text);
            float x = right - text.measureText(mm);
            text.setColor(Color.argb((int) (a * colon), 255, 255, 255));
            Emo.text(c, ":", x, y - 4 * s, text);
            x -= text.measureText(":") + 2 * s;
            text.setColor(Color.argb(a, 255, 255, 255));
            Emo.text(c, hh, x, y, text);
            x -= text.measureText(hh) + 16 * s;
            text.setTextSize(21 * s);
            text.setColor(sec(head));
            Emo.text(c, date, x, y - 2 * s, text);
        }

        /** 手机手柄说明卡：左边二维码，右边三步说明和网址。 */
        private void drawPhoneCard(Canvas c, int w, int h) {
            float t = easeOutCubic(Math.min(1, (time - phoneT) / 0.3f));
            int al = (int) (255 * t);
            paint.setColor(Color.argb((int) (190 * t), 10, 10, 30));
            c.drawRect(0, 0, w, h, paint);
            c.save();
            float k = 0.92f + 0.08f * t;
            c.scale(k, k, X(800), Y(450));
            paint.setColor(Color.argb(al, 255, 255, 255));
            rect.set(X(200), Y(130), X(1400), Y(770));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);

            String url = PhonePad.url();
            if (!url.equals(phoneUrl)) { phoneUrl = url; phoneQr = url.length() > 0 ? Qr.encode(url) : null; }
            float qx = 270, qy = 230, qs = 400;
            paint.setColor(Color.argb(al, 245, 245, 250));
            rect.set(X(qx - 24), Y(qy - 24), X(qx + qs + 24), Y(qy + qs + 24));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            if (phoneQr != null) {
                int n = phoneQr.length;
                float cell = qs / n;
                paint.setColor(Color.argb(al, 30, 30, 50));
                for (int y = 0; y < n; y++)
                    for (int x = 0; x < n; x++)
                        if (phoneQr[y][x]) c.drawRect(X(qx + x * cell), Y(qy + y * cell), X(qx + (x + 1) * cell) + 1, Y(qy + (y + 1) * cell) + 1, paint);
            } else {
                text.setTextSize(34 * s);
                text.setColor(Color.argb(al, 120, 120, 140));
                Emo.text(c, "电视还没连上 Wi-Fi", X(qx + qs / 2), Y(qy + qs / 2), text);
            }

            text.setTextAlign(Paint.Align.LEFT);
            text.setFakeBoldText(true);
            text.setTextSize(58 * s);
            text.setColor(Color.argb(al, 57, 73, 171));
            Emo.text(c, "📱 手机当手柄", X(760), Y(250), text);
            text.setFakeBoldText(false);
            text.setTextSize(34 * s);
            text.setColor(Color.argb(al, 59, 42, 47));
            Emo.text(c, "1  手机连上和电视一样的 Wi-Fi", X(760), Y(340), text);
            Emo.text(c, "2  用手机浏览器扫左边的码", X(760), Y(395), text);
            Emo.text(c, "    或者直接输入网址：", X(760), Y(450), text);
            text.setFakeBoldText(true);
            text.setTextSize(46 * s);
            text.setColor(Color.argb(al, 216, 67, 21));
            Emo.text(c, url.length() > 0 ? url : "—", X(760), Y(520), text);
            text.setFakeBoldText(false);
            text.setTextSize(34 * s);
            int n = PhonePad.clients();
            text.setColor(Color.argb(al, n > 0 ? 46 : 140, n > 0 ? 125 : 140, n > 0 ? 50 : 150));
            StringBuilder who = new StringBuilder();
            for (int pn : PhonePad.players()) { if (who.length() > 0) who.append("、"); who.append(pn).append("P"); }
            Emo.text(c, n > 0 ? "✅ 已连接：" + who + "（1P 当遥控器，2P 当手柄）" : "等手机连上……", X(760), Y(600), text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb((int) (170 * t), 59, 42, 47));
            Emo.text(c, "双人游戏：第二台手机就是 2P", X(760), Y(650), text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb((int) (160 * t), 59, 42, 47));
            Emo.text(c, "按任意键关闭", X(760), Y(715), text);
            c.restore();
        }
    }
}
