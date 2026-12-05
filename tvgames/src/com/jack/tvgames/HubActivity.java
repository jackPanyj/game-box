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
 * 小游戏盒子：把自制的小游戏按「动作」「益智」两类排成两行，方向键选、OK 进入。
 * 各个游戏自己不再出现在桌面上，只从这里进。
 */
public class HubActivity extends Activity {
    private HubView hub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AdbKeeper.onHubOpen(this);   // 开机广播万一被系统拦了，打开盒子时也补一次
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
    }

    @Override
    protected void onPause() {
        super.onPause();
        hub.hidden = true;
        PhonePad.onChange = null;
        PhonePad.stop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (hub.phoneCardOpen()) {   // 二维码卡片开着：任意键关掉
            if (event.getRepeatCount() == 0) hub.closePhoneCard();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish();
            return true;
        }
        if (hub.key(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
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
            + "firework 0-5,drum 0-5,piano 0-5,dressup 0-3,room 1-5";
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
        // 分类（一行一类）；没装的游戏不显示
        private static final String[] ROW_NAMES = {"🏃  跑跳冒险", "👫  两个人玩", "🎯  瞄准射击", "🧩  消除益智", "🧠  动脑解谜", "♟  棋牌", "🏡  经营养成", "📚  学习启蒙", "🎵  音乐和创意"};
        private final Game[][] ALL = {
                {
                        new Game("com.jack.tvdino", ".DinoActivity", "小恐龙快跑", "跳过仙人掌和石头，空中还能二段跳"),
                        new Game("com.jack.tvcross", ".CrossActivity", "小鸭过马路", "躲开小汽车，踩着木头过河回家"),
                        new Game("com.jack.tvhop", ".HopActivity", "跳跳冒险", "跑跑跳跳闯关，踩小怪、吃金币、找旗子"),
                        new Game("com.jack.tvmaze", ".MazeActivity", "迷宫吃豆豆", "在迷宫里吃豆豆，别被小云朵抓到"),
                        new Game("com.jack.tvlane", ".LaneActivity", "三道快跑", "换道、跳跃、滑铲，一直往前跑"),
                        new Game("com.jack.tvsnow", ".SnowActivity", "雪球小勇士", "把小怪裹成雪球，踢出去撞倒一串"),
                        new Game("com.jack.tvflap", ".FlapActivity", "扑扑小鸟", "按 OK 扑扇翅膀，从缝里飞过去"),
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
                },
                {
                        new Game("com.jack.tvmole", ".MoleActivity", "打地鼠", "60 秒敲地鼠，金地鼠加时间，别敲小兔子"),
                        new Game("com.jack.tvhoop", ".HoopActivity", "投篮高手", "看准力量，把球投进篮筐"),
                        new Game("com.jack.tvpenalty", ".PenaltyActivity", "点球大战", "瞄准射门，再当一回守门员"),
                        new Game("com.jack.tvshooter", ".ShooterActivity", "星空战机", "驾驶战机打敌机，还有大首领"),
                        new Game("com.jack.tvrungun", ".RunGunActivity", "泡泡突击队", "横版闯关，用泡泡枪打机器人，可以两个人"),
                        new Game("com.jack.tvtank", ".TankActivity", "小坦克保卫战", "保护基地，可以两个人一起玩"),
                        new Game("com.jack.tvgarden", ".GardenActivity", "花园保卫战", "种下小卫士，挡住一波波小虫子"),
                },
                {
                        new Game("com.jack.tvmatch", ".MatchActivity", "消消乐", "交换相邻的水果，三个连成一线就消掉"),
                        new Game("com.jack.tvbubble", ".BubbleActivity", "泡泡射击", "瞄准发射泡泡，三个一样的颜色就会破"),
                        new Game("com.jack.tvsnake", ".SnakeActivity", "贪吃蛇", "吃得越多越长，别撞到自己"),
                        new Game("com.jack.tvblocks", ".BlocksActivity", "落方块", "拼满一行就消掉"),
                },
                {
                        new Game("com.jack.tvmemory", ".MemoryActivity", "记忆翻牌", "翻开卡片，找出一样的两张"),
                        new Game("com.jack.tvsimon", ".SimonActivity", "跟我学", "记住小动物唱的顺序，再唱一遍"),
                        new Game("com.jack.tvsort", ".SortActivity", "颜色排排队", "把同色的球放进同一根试管"),
                        new Game("com.jack.tvtangram", ".TangramActivity", "七巧板", "用七块板拼出小动物和房子"),
                        new Game("com.jack.tvroll", ".RollActivity", "滚滚球闯关", "推箱子、踩开关，让小球滚到饼干那里"),
                        new Game("com.jack.tvoneline", ".OneLineActivity", "一笔画", "一笔画完所有线，不能走回头路"),
                        new Game("com.jack.tvrobot", ".RobotActivity", "小机器人编程", "排好指令，让小机器人走到终点"),
                },
                {
                        new Game("com.jack.tvludo", ".LudoActivity", "飞行棋", "掷骰子起飞，先让飞机都回家"),
                        new Game("com.jack.tvgomoku", ".GomokuActivity", "五子棋", "五颗连成一线就赢，可以和电脑下"),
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
                        new Game("com.jack.tvanimal", ".AnimalActivity", "动物朋友", "送小动物回家，猜猜谁的影子"),
                        new Game("com.jack.tvvehicle", ".VehicleActivity", "交通工具", "认识陆海空的各种车船飞机"),
                        new Game("com.jack.tvbody", ".BodyActivity", "认识身体", "认识五官和身体，养成好习惯"),
                        new Game("com.jack.tvdiff", ".DiffActivity", "找不同", "两幅画有哪里不一样？"),
                        new Game("com.jack.tvjigsaw", ".JigsawActivity", "拼拼图", "把碎片拼成完整的图画"),
                        new Game("com.jack.tvseason", ".SeasonActivity", "四季天气", "春夏秋冬，晴雨雪风，今天穿什么"),
                        new Game("com.jack.tvsafe", ".SafeActivity", "安全小卫士", "红绿灯、过马路，做安全小卫士"),
                        new Game("com.jack.tvabc", ".AbcActivity", "字母乐园", "认识 26 个英文字母"),
                        new Game("com.jack.tvhanzi", ".HanziActivity", "认字卡片", "看图认汉字"),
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
        private Game[][] rows = ALL;
        private String[] rowNames = ROW_NAMES;
        private float[] sx = new float[ROW_NAMES.length];   // 每一行的横向滚动
        private float sy;                                    // 整页的纵向滚动

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private Sfx sfx = new Sfx();
        private int row, col;
        // 家长设置：宝宝模式、休息提醒（关 / 15 / 20 / 30 分钟）。topSel：-1 在卡片上，0/1 在顶部两个开关上
        private static final int[] REST_MIN = {0, 15, 20, 30};
        private boolean baby;
        private int restIdx, topSel = -1;
        private int grade = -1;          // 首页按年级推荐：适合的排前面，其余排后面并变暗
        private int[] fitCount = new int[0];
        private float cardT0;            // 卡片出场动画的起点（切年级时重新播一遍）
        private float topK0 = 1, topK1 = 1, topK2 = 1, topK3 = 1, topPop0, topPop1, topPop3;
        // 手机手柄二维码卡片
        private boolean phoneCard;
        private float phoneT;
        private String phoneUrl = "";
        private boolean[][] phoneQr;
        private float hx, hy, hw = -1;     // 选框位置（缓动跟随）
        private float time, pressT = -1;   // pressT >= 0：正在“按下去”准备打开游戏
        boolean hidden;
        private boolean frameScheduled;
        private long lastFrame;
        private Shader bg;
        private int bgH = -1;

        HubView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hub", Context.MODE_PRIVATE);
            row = Math.min(rows.length - 1, prefs.getInt("row", 0));
            baby = prefs.getBoolean("baby", false);
            restIdx = Math.max(0, Math.min(REST_MIN.length - 1, prefs.getInt("rest", 2)));
            grade = Math.max(-1, Math.min(GRADES.length - 1, prefs.getInt("grade", -1)));
            col = Math.min(rows[row].length - 1, prefs.getInt("col", 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            setFocusable(true);
            loadBanners();
        }

        private void loadBanners() {
            PackageManager pm = getContext().getPackageManager();
            String me = getContext().getPackageName();
            for (Game[] r : ALL)
                for (Game g : r) {
                    // 合集版（build-bundle.sh 打的包）：游戏和封面都在本 APK 里，封面叫 banner_<游戏目录名>
                    int rid = getResources().getIdentifier("banner_" + g.pkg.substring(g.pkg.lastIndexOf('.') + 1), "drawable", me);
                    if (rid != 0) {
                        g.installed = true; g.inside = true;
                        g.banner = getResources().getDrawable(rid);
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
            filterInstalled();
        }

        /** 只留下装了的游戏；某一类一个都没装就整行不显示。选了年级时，每行里适合的排前面（各自保持原顺序）。 */
        private void filterInstalled() {
            java.util.ArrayList<Game[]> keep = new java.util.ArrayList<>();
            java.util.ArrayList<String> names = new java.util.ArrayList<>();
            java.util.ArrayList<Integer> fits = new java.util.ArrayList<>();
            for (int r = 0; r < ROW_NAMES.length; r++) {
                java.util.ArrayList<Game> gs = new java.util.ArrayList<>(), later = new java.util.ArrayList<>();
                for (Game g : ALL[r]) if (g.installed) (g.fits(grade) ? gs : later).add(g);
                int n = gs.size();
                gs.addAll(later);
                if (!gs.isEmpty()) { keep.add(gs.toArray(new Game[0])); names.add(ROW_NAMES[r]); fits.add(n); }
            }
            if (keep.isEmpty()) { keep.add(ALL[0]); names.add(ROW_NAMES[0]); fits.add(ALL[0].length); }
            fitCount = new int[fits.size()];
            for (int i = 0; i < fitCount.length; i++) fitCount[i] = fits.get(i);
            rows = keep.toArray(new Game[0][]);
            rowNames = names.toArray(new String[0]);
            sx = new float[rows.length];
            row = Math.min(row, rows.length - 1);
            col = Math.min(col, rows[row].length - 1);
        }

        void onReturn() {
            hidden = false;
            pressT = -1;
            loadBanners();
            time = 0;   // 每次回来都重新播放出场动画
            cardT0 = 0;
            for (Game[] r : rows) for (Game g : r) { g.appear = 0; g.k = 1; }
            lastFrame = 0;
            kick();
        }

        // ------------------------------------------------------------ 按键

        boolean key(int k, int repeat) {
            if (pressT >= 0) return true;
            if (topSel >= 0) return topKey(k, repeat);
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (col > 0) { col--; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (col < rows[row].length - 1) { col++; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (row > 0) { col = nearestCol(row - 1); row--; sound(Sfx.ROW); }
                    else { topSel = 0; sound(Sfx.ROW); }   // 第一行再往上：到顶部的家长开关
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (row < rows.length - 1) { col = nearestCol(row + 1); row++; sound(Sfx.ROW); } else sound(Sfx.BUMP);
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_SPACE:
                    if (repeat == 0) {
                        if (rows[row][col].installed) { pressT = 0; sound(Sfx.OPEN); }
                        else sound(Sfx.BUMP);
                    }
                    break;
                default:
                    return false;
            }
            prefs.edit().putInt("row", row).putInt("col", col).apply();
            kick();
            return true;
        }

        /** 换行时，挑新的一行里在屏幕上离当前卡片最近的那张。 */
        private int nearestCol(int nr) {
            float x = cardX(row, col);
            int best = 0;
            float bd = Float.MAX_VALUE;
            for (int c = 0; c < rows[nr].length; c++) {
                float d = Math.abs(cardX(nr, c) - x);
                if (d < bd) { bd = d; best = c; }
            }
            return best;
        }

        void phoneChanged() { kick(); }

        boolean phoneCardOpen() { return phoneCard; }

        void closePhoneCard() { phoneCard = false; sound(Sfx.ROW); kick(); }

        private static final int[] TOP_ORDER = {2, 3, 0, 1};   // 顶部四个按钮从左到右：手机手柄、年级、宝宝模式、休息提醒

        /** 顶部开关：◀ ▶ 切换，OK 改设置，▼ 回到卡片。 */
        private boolean topKey(int k, int repeat) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int pos = 0;
                    for (int i = 0; i < TOP_ORDER.length; i++) if (TOP_ORDER[i] == topSel) pos = i;
                    int np = Math.max(0, Math.min(TOP_ORDER.length - 1, pos + (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1)));
                    if (np != pos) { topSel = TOP_ORDER[np]; sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    break;
                }
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    topSel = -1; sound(Sfx.ROW); break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    sound(Sfx.BUMP); break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_SPACE:
                    if (repeat > 0) return true;
                    if (topSel == 2) { phoneCard = true; phoneT = time; }
                    else if (topSel == 3) changeGrade();
                    else if (topSel == 0) { baby = !baby; topPop0 = 1; prefs.edit().putBoolean("baby", baby).apply(); }
                    else { restIdx = (restIdx + 1) % REST_MIN.length; topPop1 = 1; prefs.edit().putInt("rest", restIdx).apply(); }
                    sound(Sfx.OPEN);
                    break;
                default:
                    return false;
            }
            kick();
            return true;
        }

        /** 年级按 全部 → 小班 → … → 三年级+ → 全部 轮换；重新排序后焦点回到当前行第一张，卡片重新弹出来。 */
        private void changeGrade() {
            grade = grade + 1 >= GRADES.length ? -1 : grade + 1;
            topPop3 = 1;
            Game cur = rows[row][col];
            filterInstalled();
            col = 0;
            for (Game[] r : rows) for (Game g : r) { g.appear = 0; g.k = 1; }
            cardT0 = time;
            java.util.Arrays.fill(sx, 0);
            prefs.edit().putInt("grade", grade).putInt("row", row).putInt("col", col).apply();
        }

        private void launch(Game g) {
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
            // 选中的那行横向滚动，让选中的卡片尽量在中间；整页纵向滚动，让选中的行在可视区里（都是缓出）
            float rowW = rows[row].length * (CW + GAP) - GAP, view = W - 2 * LEFT;
            float tx = Math.max(0, Math.min(Math.max(0, rowW - view), col * (CW + GAP) + CW / 2 - view / 2));
            sx[row] += (tx - sx[row]) * Math.min(1, dt * 9);
            float total = rows.length * ROWH, viewH = BOTTOM - TOP;
            float ty = Math.max(0, Math.min(Math.max(0, total - viewH + OFF - 46), row * ROWH + ROWH / 2 - viewH / 2));
            sy += (ty - sy) * Math.min(1, dt * 9);
            for (int r = 0; r < rows.length; r++)
                for (int c = 0; c < rows[r].length; c++) {
                    Game g = rows[r][c];
                    g.appear = Math.max(0, Math.min(1, (time - cardT0 - 0.06f * (r * 2 + Math.min(c, 7))) / 0.5f));   // 一张接一张弹出来
                    float target = r == row && c == col && topSel < 0 ? 1.12f : 1f;
                    g.k += (target - g.k) * Math.min(1, dt * 12);                     // 放大缩小都是缓出
                }
            if (pressT >= 0) {
                pressT += dt;
                if (pressT >= 0.32f && pressT - dt < 0.32f) launch(rows[row][col]);
            }
            invalidate();
            kick();   // 选中卡片有呼吸光，界面显示时一直刷新；切走就停
        }

        // ------------------------------------------------------------ 绘制

        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }

        private float s, ox, oy, targetX, targetY;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private static final float GAP = 28, CW = 232, CH = 130, ROWH = 252, LEFT = 70, TOP = 138, BOTTOM = 830;
        private float cardX(int r, int c) { return LEFT + c * (CW + GAP) - sx[r]; }
        private static final float OFF = 70;   // 卡片区顶到第一行卡片的距离，留出分类标题（34 号字）的位置，别被裁剪框切掉
        private float cardY(int r) { return TOP + OFF + r * ROWH - sy; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(40, 53, 147), Color.rgb(74, 20, 140), Color.rgb(25, 30, 70)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;

            // 背景上慢慢飘的圆点
            for (int i = 0; i < 18; i++) {
                float px = (i * 263 % 1600) + (float) Math.sin(time * 0.3 + i) * 30;
                float py = (i * 149 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 25;
                paint.setColor(Color.argb(22, 255, 255, 255));
                c.drawCircle(X(px), Y(py), (20 + i % 5 * 14) * s, paint);
            }

            float head = easeOutCubic(Math.min(1, time / 0.5f));
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * head), 255, 255, 255));
            c.drawText("小游戏", X(80), Y(95 - 30 * (1 - head)), text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb((int) (170 * head), 255, 255, 255));
            c.drawText("OK 开始", X(300), Y(90 - 30 * (1 - head)), text);
            drawTop(c, head);

            // 选框目标位置；hx/hy 缓动跟随
            targetX = cardX(row, col) + CW / 2;
            targetY = cardY(row) + CH / 2;
            if (hw < 0) { hx = targetX; hy = targetY; hw = 1; }
            hx += (targetX - hx) * 0.22f;
            hy += (targetY - hy) * 0.22f;

            c.save();
            c.clipRect(0, Y(TOP), getWidth(), Y(BOTTOM));   // 卡片区域：上下滚动时不压到标题和底部介绍
            for (int r = 0; r < rows.length; r++) {
                if (cardY(r) > BOTTOM + 40 || cardY(r) + CH < TOP - 60) continue;
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(34 * s);
                float edge = Math.max(0, Math.min(1, (cardY(r) - 30 - 34 - TOP + 12) / 18));   // 滚到上沿时渐隐，不被切成半截
                text.setColor(Color.argb((int) ((r == row ? 255 : 150) * head * edge), 255, 255, 255));
                c.drawText(rowNames[r] + "  " + (grade < 0 ? String.valueOf(rows[r].length)
                        : "适合 " + fitCount[r] + " / " + rows[r].length), X(LEFT), Y(cardY(r) - 30), text);
                float rowW = rows[r].length * (CW + GAP) - GAP;   // 两边还有没露出来的卡片：画个小箭头
                text.setTextSize(40 * s);
                text.setColor(Color.argb((int) (150 + 80 * Math.sin(time * 4)), 255, 255, 255));
                if (sx[r] > 4) c.drawText("‹", X(22), Y(cardY(r) + CH / 2 + 14), text);
                if (rowW - sx[r] > W - 2 * LEFT + 4) c.drawText("›", X(W - 48), Y(cardY(r) + CH / 2 + 14), text);
            }
            // 选框（在卡片后面发光）
            float glow = 0.6f + 0.4f * (float) Math.sin(time * 3);
            Game sel = rows[row][col];
            float sk = sel.k;
            paint.setColor(Color.argb((int) (90 + 60 * glow), 255, 213, 79));
            rect.set(X(hx - CW / 2 * sk - 12), Y(hy - CH / 2 * sk - 12), X(hx + CW / 2 * sk + 12), Y(hy + CH / 2 * sk + 12));
            if (time > 0.3f && topSel < 0) c.drawRoundRect(rect, 24 * s, 24 * s, paint);

            for (int r = 0; r < rows.length; r++) {
                if (cardY(r) > BOTTOM + 40 || cardY(r) + CH < TOP - 60) continue;
                for (int col2 = 0; col2 < rows[r].length; col2++) {
                    float x = cardX(r, col2);
                    if (x > W + 20 || x + CW < -20) continue;   // 屏幕外的不画
                    drawCard(c, r, col2);
                }
            }
            c.restore();

            // 底部：选中游戏的介绍
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(36 * s);
            text.setColor(Color.argb((int) (230 * head), 255, 255, 255));
            String hint = sel.gradeHint(grade);
            String line = !sel.installed ? "这个游戏还没装" : hint.isEmpty() ? sel.desc : sel.desc + "（" + hint + "）";
            float fit = text.measureText(line) / s;   // 太长就缩小字号，别压到右下角的时钟
            if (fit > 860) text.setTextSize(Math.max(26, 36 * 860 / fit) * s);
            c.drawText(line, X(W / 2), Y(882), text);

            drawClock(c, head);

            if (phoneCard) drawPhoneCard(c, w, h);

            if (pressT >= 0) {   // 打开游戏：屏幕渐暗
                float t = Math.min(1, pressT / 0.32f);
                paint.setColor(Color.argb((int) (255 * t * t), 10, 10, 30));
                c.drawRect(0, 0, w, h, paint);
            }
        }

        private final java.util.Calendar cal = java.util.Calendar.getInstance();
        private static final String[] WEEK = {"日", "一", "二", "三", "四", "五", "六"};

        /** 右下角的时钟：大字时:分（冒号每秒闪一下），左边小字日期和星期。 */
        private void drawClock(Canvas c, float head) {
            long now = System.currentTimeMillis();
            cal.setTimeInMillis(now);
            String hh = String.format(java.util.Locale.US, "%d", cal.get(java.util.Calendar.HOUR_OF_DAY));
            String mm = String.format(java.util.Locale.US, "%02d", cal.get(java.util.Calendar.MINUTE));
            String date = (cal.get(java.util.Calendar.MONTH) + 1) + "月" + cal.get(java.util.Calendar.DAY_OF_MONTH) + "日 周"
                    + WEEK[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1];
            float ms = now % 1000;
            float colon = 0.35f + 0.65f * (float) Math.pow(Math.cos(ms / 1000.0 * Math.PI), 2);   // 冒号缓缓明暗

            float y = Y(884 + 30 * (1 - head));
            float right = X(W - 64);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTextSize(48 * s);
            int a = (int) (235 * head);
            text.setColor(Color.argb(a, 255, 255, 255));
            c.drawText(mm, right, y, text);
            float x = right - text.measureText(mm);
            text.setColor(Color.argb((int) (a * colon), 255, 255, 255));
            c.drawText(":", x, y - 4 * s, text);
            x -= text.measureText(":") + 2 * s;
            text.setColor(Color.argb(a, 255, 255, 255));
            c.drawText(hh, x, y, text);
            x -= text.measureText(hh) + 18 * s;
            text.setTextSize(24 * s);
            text.setColor(Color.argb((int) (170 * head), 255, 255, 255));
            c.drawText(date, x, y - 2 * s, text);
        }

        /** 顶部右边的两个家长开关，选中时放大、发光；改设置时弹一下。 */
        private void drawTop(Canvas c, float head) {
            topK0 += ((topSel == 0 ? 1.1f : 1f) - topK0) * 0.2f;
            topK1 += ((topSel == 1 ? 1.1f : 1f) - topK1) * 0.2f;
            topK2 += ((topSel == 2 ? 1.1f : 1f) - topK2) * 0.2f;
            topK3 += ((topSel == 3 ? 1.1f : 1f) - topK3) * 0.2f;
            topPop0 = Math.max(0, topPop0 - 0.06f); topPop1 = Math.max(0, topPop1 - 0.06f); topPop3 = Math.max(0, topPop3 - 0.06f);
            String a = "👶 宝宝模式：" + (baby ? "开" : "关");
            String b = "⏰ 休息提醒：" + (REST_MIN[restIdx] == 0 ? "关" : REST_MIN[restIdx] + " 分钟");
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(26 * s);
            float wa = Math.max(text.measureText("👶 宝宝模式：开"), text.measureText(a)) / s + 40;
            float wb = Math.max(text.measureText("⏰ 休息提醒：30 分钟"), text.measureText(b)) / s + 40;
            float y = 78 - 30 * (1 - head), xb = 1555 - wb / 2, xa = xb - wb / 2 - 20 - wa / 2;
            int nph = PhonePad.clients();
            String ph = "📱 手机手柄" + (nph > 0 ? " · " + nph : "");
            float wp = Math.max(text.measureText("📱 手机手柄 · 4"), text.measureText(ph)) / s + 40;
            String gs = "🎒 " + (grade < 0 ? "全部年级" : GRADES[grade]);
            float wg = text.measureText("🎒 全部年级") / s + 40;
            float xg = xa - wa / 2 - 20 - wg / 2;
            float xp = xg - wg / 2 - 20 - wp / 2;
            pillTop(c, xp, y, wp, ph, topSel == 2, nph > 0, topK2, head);
            pillTop(c, xg, y, wg, gs, topSel == 3, grade >= 0, topK3 * (1 + 0.15f * (float) Math.sin(topPop3 * Math.PI)), head);
            pillTop(c, xa, y, wa, a, topSel == 0, baby, topK0 * (1 + 0.15f * (float) Math.sin(topPop0 * Math.PI)), head);
            pillTop(c, xb, y, wb, b, topSel == 1, restIdx > 0, topK1 * (1 + 0.15f * (float) Math.sin(topPop1 * Math.PI)), head);
            if (topSel >= 0) {
                text.setTextSize(22 * s);
                text.setColor(Color.argb((int) (190 * head), 255, 255, 255));
                c.drawText(topSel == 2 ? "手机当手柄 · OK 显示二维码 · ▼ 回去选游戏"
                                : topSel == 3 ? "按年级推荐游戏 · OK 切换 · ▼ 回去选游戏" : "家长设置 · OK 切换 · ▼ 回去选游戏",
                        X(1555 - (wa + wb + wp + wg + 60) / 2), Y(y + 52), text);
            }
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
                c.drawText("电视还没连上 Wi-Fi", X(qx + qs / 2), Y(qy + qs / 2), text);
            }

            text.setTextAlign(Paint.Align.LEFT);
            text.setFakeBoldText(true);
            text.setTextSize(58 * s);
            text.setColor(Color.argb(al, 57, 73, 171));
            c.drawText("📱 手机当手柄", X(760), Y(250), text);
            text.setFakeBoldText(false);
            text.setTextSize(34 * s);
            text.setColor(Color.argb(al, 59, 42, 47));
            c.drawText("1  手机连上和电视一样的 Wi-Fi", X(760), Y(340), text);
            c.drawText("2  用手机浏览器扫左边的码", X(760), Y(395), text);
            c.drawText("    或者直接输入网址：", X(760), Y(450), text);
            text.setFakeBoldText(true);
            text.setTextSize(46 * s);
            text.setColor(Color.argb(al, 216, 67, 21));
            c.drawText(url.length() > 0 ? url : "—", X(760), Y(520), text);
            text.setFakeBoldText(false);
            text.setTextSize(34 * s);
            int n = PhonePad.clients();
            text.setColor(Color.argb(al, n > 0 ? 46 : 140, n > 0 ? 125 : 140, n > 0 ? 50 : 150));
            StringBuilder who = new StringBuilder();
            for (int pn : PhonePad.players()) { if (who.length() > 0) who.append("、"); who.append(pn).append("P"); }
            c.drawText(n > 0 ? "✅ 已连接：" + who + "（1P 当遥控器，2P 当手柄）" : "等手机连上……", X(760), Y(600), text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb((int) (170 * t), 59, 42, 47));
            c.drawText("双人游戏：第二台手机就是 2P", X(760), Y(650), text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb((int) (160 * t), 59, 42, 47));
            c.drawText("按任意键关闭", X(760), Y(715), text);
            c.restore();
        }

        private void pillTop(Canvas c, float cx, float cy, float w, String str, boolean focus, boolean on, float k, float head) {
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            if (focus) {
                paint.setColor(Color.argb((int) ((140 + 60 * Math.sin(time * 3)) * head), 255, 213, 79));
                rect.set(X(cx - w / 2 - 8), Y(cy - 30), X(cx + w / 2 + 8), Y(cy + 30));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            }
            paint.setColor(on ? Color.argb((int) (230 * head), 102, 187, 106) : Color.argb((int) (70 * head), 255, 255, 255));
            rect.set(X(cx - w / 2), Y(cy - 24), X(cx + w / 2), Y(cy + 24));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            text.setColor(Color.argb((int) (255 * head), 255, 255, 255));
            c.drawText(str, X(cx), Y(cy + 9), text);
            c.restore();
        }

        private void drawCard(Canvas c, int r, int ci) {
            Game g = rows[r][ci];
            float e = easeOutBack(g.appear);
            if (g.appear <= 0) return;
            float x = cardX(r, ci), y = cardY(r) + (1 - e) * 120;
            float k = g.k;
            boolean selected = r == row && ci == col;
            if (selected && pressT >= 0) {   // 按下去：先缩一下再弹大
                float p = Math.min(1, pressT / 0.32f);
                k *= p < 0.35f ? 1 - 0.1f * (p / 0.35f) : 0.9f + 0.35f * easeOutCubic((p - 0.35f) / 0.65f);
            }
            float cx = x + CW / 2, cy = y + CH / 2;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            // 影子
            paint.setColor(Color.argb(selected ? 110 : 60, 0, 0, 0));
            rect.set(X(x + 6), Y(y + 10), X(x + CW + 6), Y(y + CH + 10));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            // 横幅图
            c.save();
            rect.set(X(x), Y(y), X(x + CW), Y(y + CH));
            clip.reset();
            clip.addRoundRect(rect, 16 * s, 16 * s, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            if (g.banner != null) {
                g.banner.setBounds((int) X(x), (int) Y(y), (int) X(x + CW), (int) Y(y + CH));
                g.banner.setAlpha(255);
                g.banner.draw(c);
            } else {
                paint.setColor(Color.argb(80, 255, 255, 255));
                c.drawRect(rect, paint);
            }
            boolean fit = g.fits(grade);
            if (!selected) {   // 没选中的稍微暗一点；不适合当前年级的更暗
                paint.setColor(Color.argb(fit ? 70 : 165, 0, 0, 20));
                c.drawRect(rect, paint);
            }
            c.restore();
            // 名字
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize((selected ? 30 : 26) * s);
            text.setColor(selected ? Color.WHITE : Color.argb(fit ? 190 : 95, 255, 255, 255));
            c.drawText(g.name, X(cx), Y(y + CH + 40), text);
            c.restore();
        }
    }
}
