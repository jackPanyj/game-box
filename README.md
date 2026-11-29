# 电视小游戏合集

给家里小朋友在安卓电视上玩的74 个小游戏。全部用 Canvas 手绘：图案、音效、背景音乐都由代码生成，没有图片和音频素材，每个游戏的安装包只有二三十 KB。界面是中文，用遥控器或手柄操作，动画都带缓动效果。

## 手机当手柄

手机和电视连同一个 Wi-Fi，在游戏盒子顶部选「📱 手机手柄」按 OK，用手机扫二维码（或在浏览器输入网址），就是一个手柄：方向键、OK、返回，所有游戏都能用，不用装 App。

## 归档的游戏

2026-11-29 精简：47 个玩法重复或不太适合的游戏挪进了 `archive/`，不再编译、不在盒子里显示，代码保留。想恢复就 `git mv archive/tv<id> .`，再把它加回 `tvgames` 的游戏列表。

## 游戏盒子

`tvgames`（小游戏）是唯一会出现在电视桌面上的入口。其他 74 个游戏都不在桌面上显示，从盒子里分 10 类进入：

| 分类 | 数量 | 游戏 |
| --- | --- | --- |
| 🏃 跑跳冒险 | 7 | 小恐龙快跑 `tvdino`、跳跳冒险 `tvhop`、雪球小勇士 `tvsnow`、扑扑小鸟 `tvflap`、三道快跑 `tvlane`、小鸭过马路 `tvcross`、迷宫吃豆豆 `tvmaze` |
| 🎯 射击对战 | 6 | 泡泡突击队 `tvrungun`、星空战机 `tvshooter`、小坦克保卫战 `tvtank`、炸弹小子 `tvbomb`、花园保卫战 `tvgarden`、打地鼠 `tvmole` |
| 🗺 冒险 | 2 | 坦克大冒险 `tvtankrpg`、小怪物伙伴 `tvmonster` |
| 🧩 消除益智 | 5 | 消消乐 `tvmatch`、泡泡射击 `tvbubble`、2048 `tv2048`、落方块 `tvblocks`、贪吃蛇 `tvsnake` |
| 🧠 动脑解谜 | 10 | 滚滚球闯关 `tvroll`、小机器人编程 `tvrobot`、七巧板 `tvtangram`、反射光线 `tvlight`、一笔画 `tvoneline`、颜色排排队 `tvsort`、搬塔游戏 `tvhanoi`、数独 `tvsudoku`、跟我学 `tvsimon`、记忆翻牌 `tvmemory` |
| ♟ 棋牌 | 4 | 五子棋 `tvgomoku`、中国象棋 `tvxiangqi`、黑白棋 `tvreversi`、飞行棋 `tvludo` |
| ⚽ 体育竞技 | 5 | 小车大赛 `tvracer`、弹珠台 `tvpinball`、点球大战 `tvpenalty`、投篮高手 `tvhoop`、运动会 `tvsprint` |
| 🏡 经营养成 | 5 | 我的小宠物 `tvpet`、开心小农场 `tvfarm`、小小餐厅 `tvcafe`、蛋糕小屋 `tvbakery`、梦幻水族箱 `tvaquarium` |
| 📚 学习启蒙 | 25 | 口算小达人 `tvmath`、数一数 `tvcount`、认识时钟 `tvclock`、认字卡片 `tvhanzi`、字母乐园 `tvabc`、形状颜色 `tvshapes`、找不同 `tvdiff`、拼拼图 `tvjigsaw`、拼音拼读 `tvpinyin`、笔画笔顺 `tvstroke`、古诗填空 `tvpoem`、乘法口诀 `tvtimes`、凑十和加减 `tvten`、单词乐园 `tvword`、动物朋友 `tvanimal`、交通工具 `tvvehicle`、四季天气 `tvseason`、认识身体 `tvbody`、认识钱币 `tvcoin`、日历星期 `tvcalendar`、安全小卫士 `tvsafe`、认识音符 `tvnote`、认识国旗 `tvflag`、太阳系 `tvspace`、成语小课堂 `tvidiom` |
| 🎵 音乐和创意 | 5 | 小熊换装 `tvdressup`、我的小房间 `tvroom`、小小钢琴 `tvpiano`、架子鼓 `tvdrum`、放烟花 `tvfirework` |

## 操作约定

- 方向键移动，OK 确认或动作。
- 返回键：游戏中打开暂停菜单，在菜单里再按一次就退出。
- 菜单里按 ▲ 开关音乐，按 ▼ 开关音效。
- 手柄的十字键和左摇杆当方向键用，A 等于 OK，B 和 Start 等于返回。
- 最高分、关卡进度、涂色作品都保存在本机。

## 编译

不用 Gradle，每个游戏目录里的 `build.sh` 直接调用 Android SDK 工具：aapt2、javac、d8、zipalign、apksigner。

需要准备：

- Android SDK，放在 `~/Library/Android/sdk`
- `build-tools/36.0.0` 和 `platforms/android-34`
- JDK 17 或更高版本
- 本机调试证书 `~/.android/debug.keystore`（口令 `android`），用来签名

```bash
sh tvdino/build.sh      # 编译单个游戏，输出 tvdino/tvdino.apk
sh build-all.sh         # 编译全部游戏
```

## 安装到电视

先在电视上打开 ADB 调试，然后：

```bash
adb connect <电视IP>:5555
sh install-all.sh <电视IP>:5555
```

最低支持 Android 5.0（minSdk 21），目标版本 Android 9（targetSdk 28），32 位电视也能运行。

## 目录结构

每个游戏一个目录：

- `AndroidManifest.xml`
- `build.sh`
- `res/`：横幅、图标（矢量图）和名字
- `src/`：
  - `XxxActivity.java`：游戏本身
  - `Sfx.java`：合成音效
  - `Music.java`：合成背景音乐

像素画的图案定义在 `tvpixel/templates.py`。运行这个脚本会校验图案并生成 `Templates.java`。
