# 电视小游戏合集

给家里小朋友在安卓电视上玩的一组小游戏。全部用 Canvas 手绘：图案、音效、背景音乐都由代码生成，没有图片和音频素材，每个游戏的安装包只有二三十 KB。界面是中文，用遥控器或手柄操作，动画都带缓动效果。

## 游戏盒子

`tvgames`（小游戏）是唯一会出现在电视桌面上的入口。其他游戏都不在桌面上显示，从盒子里分类进入：

| 分类 | 游戏 |
| --- | --- |
| 🏃 动作 | 小恐龙快跑 `tvdino`、打地鼠 `tvmole`、接水果 `tvcatch`、贪吃蛇 `tvsnake`、打砖块 `tvbreakout`、星空战机 `tvshooter`、小坦克保卫战 `tvtank` |
| 🧩 益智 | 消消乐 `tvmatch`、记忆翻牌 `tvmemory`、推箱子 `tvboxes`、2048 `tv2048`、落方块 `tvblocks`、扫雷 `tvmines` |
| 🎨 画画和音乐 | 涂色本 `tvcolor`、像素画 `tvpixel`、小小钢琴 `tvpiano` |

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
