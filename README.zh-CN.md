# 电视小游戏合集

[English](README.md) | 简体中文

给家里小朋友在安卓电视上玩的 80 个小游戏。全部用 Canvas 手绘：图案、音效、背景音乐都由代码生成，没有图片素材，每个游戏的安装包只有二三十 KB。界面是中文，用遥控器或手柄操作，动画都带缓动效果。

## 宣传片

[![宣传片封面，点开观看](docs/promo/cover.jpg)](docs/promo/promo.mp4)

点上图观看 55 秒的宣传片（[docs/promo/promo.mp4](docs/promo/promo.mp4)，720p）。游戏画面是在模拟器上实录的，配乐由代码合成。重新生成的方法见 [`promo/README.md`](promo/README.md)，发 B 站用的简介在 [`promo/description.md`](promo/description.md)。

## 手机当手柄

手机和电视连同一个 Wi-Fi，在游戏盒子顶部选「📱 手机手柄」按 OK，用手机扫二维码（或在浏览器输入网址），就是一个手柄：方向键、OK、返回，所有游戏都能用，不用装 App。

## 归档的游戏

2026-11-29 精简：59 个玩法重复、不太适合或太难的游戏挪进了 `archive/`，不再编译、不在盒子里显示，代码保留。想恢复就 `git mv archive/tv<id> .`，再把它加回 `tvgames` 的游戏列表。2026-12-07 恢复了其中已有海报封面的 10 个：2048、数独、中国象棋、黑白棋、搬塔游戏、反射光线、炸弹小子、弹珠台、小车大赛、运动会（见 `docs/favorites/design.md`）。2026-12-10 英语课本 `tvenglish` 也挪进了 `archive/`，免得它 2.7 MB 的录音占合集包的空间。2026-12-11 又恢复了 6 个和孩子最爱玩的「一格一格走」「选择题」口味接近的：冰上滑滑、找规律、小动物住哪里、比一比、量词和反义词、小怪物伙伴，封面是新画的。

## 游戏盒子

`tvgames`（小游戏）是唯一会出现在电视桌面上的入口。其他 80 个游戏都不在桌面上显示，从盒子里进入。盒子是 Apple TV 风格的左侧菜单：⭐ 为你推荐、❤️ 我的收藏（收藏了游戏才出现）、9 个分类、📱 手机手柄、⚙️ 家长设置，右边按 4 列网格显示选中的那一组。分类如下：

| 分类 | 数量 | 游戏 |
| --- | --- | --- |
| 🏃 跑跳冒险 | 11 | 小恐龙快跑 `tvdino`、跳跳冒险 `tvhop`、雪球小勇士 `tvsnow`、扑扑小鸟 `tvflap`、三道快跑 `tvlane`、小鸭过马路 `tvcross`、迷宫吃豆豆 `tvmaze`、炸弹小子 `tvbomb`、小车大赛 `tvracer`、运动会 `tvsprint`、小怪物伙伴 `tvmonster` |
| 👫 两个人玩 | 16 | 新做的抢答小擂台 `tvquiz`、拔萝卜比赛 `tvcarrot`，以及能两人一起玩的点球大战、投篮高手、打地鼠、跳跳冒险、泡泡突击队、雪球小勇士、小坦克保卫战、五子棋、飞行棋、炸弹小子、小车大赛、运动会、黑白棋、中国象棋（这几个在各自分类里也有） |
| 🎯 瞄准射击 | 8 | 泡泡突击队 `tvrungun`、星空战机 `tvshooter`、小坦克保卫战 `tvtank`、花园保卫战 `tvgarden`、打地鼠 `tvmole`、点球大战 `tvpenalty`、投篮高手 `tvhoop`、弹珠台 `tvpinball` |
| 🧩 消除益智 | 5 | 消消乐 `tvmatch`、泡泡射击 `tvbubble`、落方块 `tvblocks`、贪吃蛇 `tvsnake`、2048 `tv2048` |
| 🧠 动脑解谜 | 13 | 滚滚球闯关 `tvroll`、小机器人编程 `tvrobot`、七巧板 `tvtangram`、一笔画 `tvoneline`、颜色排排队 `tvsort`、跟我学 `tvsimon`、记忆翻牌 `tvmemory`、数独 `tvsudoku`、搬塔游戏 `tvhanoi`、反射光线 `tvlight`、冰上滑滑 `tvice`、找规律 `tvpattern`、小动物住哪里 `tvwho` |
| ♟ 棋牌 | 4 | 五子棋 `tvgomoku`、飞行棋 `tvludo`、黑白棋 `tvreversi`、中国象棋 `tvxiangqi` |
| 🏡 经营养成 | 5 | 我的小宠物 `tvpet`、开心小农场 `tvfarm`、小小餐厅 `tvcafe`、蛋糕小屋 `tvbakery`、梦幻水族箱 `tvaquarium` |
| 📚 学习启蒙 | 27 | 口算小达人 `tvmath`、数一数 `tvcount`、认识时钟 `tvclock`、认字卡片 `tvhanzi`、字母乐园 `tvabc`、形状颜色 `tvshapes`、找不同 `tvdiff`、拼拼图 `tvjigsaw`、拼音拼读 `tvpinyin`、笔画笔顺 `tvstroke`、古诗填空 `tvpoem`、乘法口诀 `tvtimes`、凑十和加减 `tvten`、单词乐园 `tvword`、动物朋友 `tvanimal`、交通工具 `tvvehicle`、四季天气 `tvseason`、认识身体 `tvbody`、认识钱币 `tvcoin`、日历星期 `tvcalendar`、安全小卫士 `tvsafe`、认识音符 `tvnote`、认识国旗 `tvflag`、太阳系 `tvspace`、成语小课堂 `tvidiom`、比一比 `tvcompare`、量词和反义词 `tvmeasure` |
| 🎵 音乐和创意 | 5 | 小熊换装 `tvdressup`、我的小房间 `tvroom`、小小钢琴 `tvpiano`、架子鼓 `tvdrum`、放烟花 `tvfirework` |

为你推荐和年级：在“家长设置”里选年级（全部年级 / 小班 / 中班 / 大班 / 一年级 / 二年级 / 三年级+），“为你推荐”就只显示适合这个年级的游戏（去掉重复）；分类里照常显示全部游戏。家长设置里还有宝宝模式（游戏变简单）、休息提醒和「画面风格」：手绘插画（默认）或简笔卡通（原来的画法）。有手绘图的游戏（目前是安全小卫士 `tvsafe`、四季天气 `tvseason`（包括穿衣服环节）、动物朋友 `tvanimal`（包括躲猫猫的草丛和大树），以及交通工具 `tvvehicle` 里的车辆、场景、小司机、小女孩、调度车和“谁来帮忙”里的情况图，还有梦幻水族箱 `tvaquarium` 里的 14 种鱼和全部 12 种水草、装饰，以及商店按钮）封面和游戏画面都会跟着切换，其他游戏两种风格下都还是卡通画。手绘插画风格下，各游戏和盒子菜单里用到的 emoji（共 370 个：图标、按钮、水果、动物、表情）也换成了手绘图。图只在 `common/emo/` 放一份，只打进合集包；所有文字绘制都经过 `Emo.text`，选简笔卡通或单独安装某个游戏时，显示系统自带的 emoji。各游戏共用的小朋友（`Toon`）和小动物（`Critter`）也是手绘的：106 种外形每种画了 5 个姿势（站着、欢呼、难过、侧身、犯困），放在 `common/chr/`，由 `ChrArt` 加载。手绘角色的大小和位置跟原来代码画的一样，动画改成整体上下弹、挤压、歪头和转身；手里拿着东西的角色，以及简笔卡通风格，仍然用代码画。手绘图放在各游戏的 `assets/<游戏>/art/`，旧封面保存为 `banner_classic.jpg`；选了简笔卡通或图片缺失时，游戏退回到代码画的图。在右边网格里按返回先回到左侧菜单，在菜单上再按返回才退出盒子。各游戏的年级范围见 `docs/grade-filter-design.md`，布局设计见 `docs/hub-redesign/design.md`。

字体：合集包里的盒子和所有游戏都用霞鹜文楷（SIL OFL 1.1），只保留用到的字和常用字，约 2 MB，放在 `common/font/`；没收进去的字由系统字体补上，单独安装的游戏 APK 用系统字体。说明见 `common/font/README.md`。

我的收藏：在任意游戏网格里按住 OK 大约半秒（或按遥控器的菜单键），就能收藏或取消收藏选中的游戏。收藏过的卡片右上角有一颗小红心，左侧「⭐ 为你推荐」下面会出现「❤️ 我的收藏」，新收藏的排在前面。短按 OK 照样进游戏，不过网格里改成了松开时才进。取消最后一个收藏后，这一项会自动隐藏。设计见 `docs/favorites/design.md`。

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

**现成的 APK。** 每次推送到 `main`，GitHub Actions（`.github/workflows/release.yml`）都会打一个合集版，发布到 [Releases](https://github.com/jackPanyj/game-box/releases) 页面，下载最新一个里的 `game-box.apk` 即可。它和本地编译用的是同一个调试证书（仓库密钥 `DEBUG_KEYSTORE_B64`），可以直接覆盖安装，存档不丢。

**盒子里的更新提示。** 合集版的版本号就是 `main` 上的提交数（`git rev-list --count HEAD`），Release 的 tag 也以它结尾（`build-日期-提交数`）。打开盒子时，盒子会在后台检查最新的 Release，最多每 6 小时查一次；有新版就把 `game-box.apk` 下载到缓存里，然后在「⚙️ 家长设置」旁边亮一个小红点。到「软件更新」那一行按 OK，会打开系统安装界面。第一次安装时，系统会要求允许「小游戏」安装应用。出错时不弹窗，那一行只会显示检查失败。只有装上带这个功能的版本以后才会提示更新，所以第一次仍然要用 `adb` 安装。设计见 [docs/update-prompt/design.md](docs/update-prompt/design.md)。

先在电视上打开 ADB 调试，然后连上电视：

```bash
adb connect <电视IP>:5555
```

**推荐：合集版，一个 APK 装全部。** `build-bundle.sh` 把游戏盒子和所有游戏打成一个 APK（约 27 MB，包名还是 `com.jack.tvgames`），装一次，盒子里所有游戏都能玩：

```bash
sh build-bundle.sh                                   # 输出 bundle/game-box.apk
adb -s <电视IP>:5555 install -r bundle/game-box.apk
```

合集版里每个游戏的存档各自独立（存档文件名前面加了游戏名）。游戏的 `assets/` 文件夹（只允许 `assets/tv<id>/` 一个子文件夹）原样打进合集，合集版和单独安装用同一个路径读取。之前单独安装的游戏，存档不会带过来。

**另一种：每个游戏一个 APK。** 用 `build-all.sh` 编译后全部安装：

```bash
sh install-all.sh <电视IP>:5555
```

两种都装了的话，盒子优先打开合集版里的游戏。

**让 ADB 一直开着（可选）。** 有些电视（比如小米）重启后约半分钟会关掉 ADB 调试。给盒子授一个权限，打开盒子时它就会把 ADB 重新打开（开机后 15 分钟内还会再复查几次）。代码里也接了开机广播，但小米关机时会强制停止盒子，开机广播送不到它，所以重启后要有人打开一次盒子，ADB 才会恢复。

```bash
adb -s <电视IP>:5555 shell pm grant com.jack.tvgames android.permission.WRITE_SECURE_SETTINGS
```

用 `install -r` 更新后授权仍然有效。注意 ADB 一直开着，同一个 Wi-Fi 下的任何设备都能控制这台电视。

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

像素画的图案定义在 `archive/tvpixel/templates.py`（该游戏已归档）。运行这个脚本会校验图案并生成 `Templates.java`。
