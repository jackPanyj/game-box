# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概况

给小朋友在 Android TV 上玩的小游戏合集（游戏内文字是中文）。每个游戏是一个独立的纯 Java 小 APK，没有图片和音频资源：画面全用 Canvas 画，音效和音乐都在代码里合成。例外是手绘插画风格要用的 `assets/` 素材。用户说明见 `README.md` / `README.zh-CN.md`。**做新游戏或大改游戏前，先读 `docs/GAME_GUIDE.md`**：这是写给 agent 的完整规范，包括目录结构、帧循环、操作、缓动、KidCare、共享角色库、封面、调参面板。

## 编译

没有 Gradle，没有依赖，也没有单元测试框架。每个游戏的 `build.sh` 直接调用 SDK 工具链：aapt2 → javac `--release 8` → d8 → zipalign → apksigner。

- 环境要求：`~/Library/Android/sdk`，装好 `build-tools/36.0.0` 和 `platforms/android-34`；JDK 17+；签名用 `~/.android/debug.keystore`（口令 `android`）。
- 目标版本：minSdk 21，targetSdk 28，只能用 Java 8 语法。要能在 32 位 Android 9 电视上跑。

```bash
sh tvdino/build.sh        # 编译单个游戏 → tvdino/tvdino.apk（最后一行输出是 apk 的 ls 结果）
sh build-all.sh           # 编译所有 tv*/，日志在 /tmp/build-<游戏>.log
sh build-bundle.sh        # 合集包：盒子 + 所有游戏 → bundle/game-box.apk
```

- 验证改动的唯一硬标准是 `sh tv<id>/build.sh` 能编过。逻辑复杂的游戏（棋类 AI、消除、物理）先用纯 Java 或 python 写一段模拟，把逻辑跑一遍。
- `sh common/smoke.sh <dir> <Activity> "<keycodes>" ...`：冒烟测试。编译后装到 `emulator-5554`，启动、按几下键、截图，再统计 FATAL 崩溃次数。
- `MSG="..." sh common/ship.sh tvaaa tvbbb`：编译 → 装到电视（`DEV`，默认 192.168.2.5:5555）→ `git commit` 并 `push`。会动电视、会推送，没让用就别跑。
- `out/`、`*.apk`、`bundle/` 都被 gitignore。

## 架构

### 两种打包方式
- **单个游戏 APK**：每个 `tv<id>/` 自成一体，包名 `com.jack.tv<id>`。Activity 只带 MAIN action，不带 LAUNCHER 分类，桌面上看不到，只能从盒子进入。
- **合集包**（`build-bundle.sh`，日常安装和 CI 发布用的都是它）：以 `tvgames` 的 res 和 Manifest 为底，把所有游戏的源码一起编译，并给每个游戏在 Manifest 里登记一个不导出的 Activity。脚本还会做这些事：
  - 用 sed 把每个游戏的 `getSharedPreferences("x")` 改成 `getSharedPreferences("tv<id>_" + "x")`，免得存档在同一个 APK 里互相覆盖。存档相关代码要保持这种直接调用的写法。
  - 游戏代码**不能引用 `R`**，因为合集包里没有各游戏自己的资源。
  - 各游戏的封面复制成 `banner_<dir>.jpg`；有手绘封面的，另带一张简笔版 `bannerc_<dir>.jpg`。
  - `tv<id>/assets/` 下**只能有 `tv<id>/` 一个文件夹**，否则脚本直接报错退出。这样单装和合集读的是同一个路径。ogg 不压缩，SoundPool 才能 openFd。
  - 字体 `common/font/wenkai.ttf`、手绘 emoji `common/emo/`、手绘角色 `common/chr/` **只放进合集包**。单装的游戏退回系统字体、系统 emoji 和代码画的角色。
  - 版本号 = `git rev-list --count HEAD`。盒子拿它和 Release tag（`build-<日期>-<提交数>`）末尾的数字比，判断有没有新版。

### 游戏盒子 `tvgames`
- 桌面上唯一的入口。游戏列表、分类、描述都写死在 `tvgames/src/com/jack/tvgames/HubActivity.java`：`ALL` 数组是分类 × `Game(pkg, ".XxxActivity", 名字, 描述)`，`GRADE_TABLE` 字符串是各游戏适合的年级范围，下标对应 `GRADES` 数组。**新增、恢复、归档游戏都要改这里。**
- 盒子启动游戏时，用 Intent extras 传家长设置：`kid_baby`、`kid_art`、`kid_rest_at`、`kid_rest_ms`。游戏里由 `KidCare.init` 读取。
- 盒子里还有 `Updater` / `UpdateInfo` / `ApkProvider`（从 GitHub Release 检查并下载新版）、`AdbKeeper`（让 ADB 保持开启）、`RestActivity`（休息提醒页）。
- 合集包里的 `Emo.java` 是盒子单独的版本，`sync-kidcare.sh` 会跳过 `tvgames`，别拿模板覆盖它。

### 共享代码：`common/*.java.tmpl` → 复制进每个游戏
这里没有共享库。共享代码以模板形式放在 `common/`，用脚本 sed 掉 `__PKG__` 后复制到每个游戏的源码目录。**游戏里的 `KidCare/Tune/Emo/ChrArt/PhonePad/Toon/Critter/Ui.java` 都是生成出来的，不要手改。改模板，再跑同步脚本**，然后挑几个游戏编译验证：
- `sh common/sync-kidcare.sh`：给所有游戏（`tvgames` 除外）同步 `KidCare`、`Tune`、`Emo`、`ChrArt`，再顺带跑 `sync-phonepad.sh`。
- `sh common/sync-kit.sh [tv<id>...]`：同步 `Toon`、`Critter`、`Ui`、`Emo`、`ChrArt`。不带参数时，只更新已经用了角色库的游戏。
- `sh common/sync-phonepad.sh [dir...]`：把 `phonepad.html` 嵌进 `PhonePad.java`，并给 Manifest 补上 INTERNET 权限。`Qr.java` 只生成到 `tvgames`。

这些模板各管什么：
- `KidCare`：每个游戏都必须在 `onCreate`、`onResume`、`onPause` 三处接上。宝宝模式看 `baby()`，画面风格看 `art()`，另外管休息提醒和字体，还负责启动和停止手机手柄。
- `Tune`：家长调参面板，用菜单键打开。
- `PhonePad`：手机手柄，是端口 8765 上的 HTTP + WebSocket 服务，收到的按键转成真正的 KeyEvent。
- `Toon` / `Critter`：Q 版小人和小动物。
- `Ui`：卡片、HUD 胶囊、粒子、缓动。
- `Emo.text`：所有带 emoji 的文字都经它画，手绘风格时画成图片。
- `ChrArt`：给 Toon / Critter 加载手绘姿势图。

### 画面风格（手绘插画 / 简笔卡通）
有手绘素材的游戏把图放在 `tv<id>/assets/tv<id>/art/`，通过各自的 `Art.java` 加载，例如 `tvsafe/src/com/jack/tvsafe/Art.java`。`KidCare.art()` 为 false，或者缺图时，**必须退回原来的代码画法**。手绘封面是 `banner.jpg`，简笔版封面留作 `banner_classic.jpg`。

### 其他目录
- `archive/`：已下架的游戏，代码还在，但不参与编译。恢复方法：`git mv archive/tv<id> .`，再加回 `HubActivity` 的列表和 `GRADE_TABLE`。
- `covergen/`：封面生成器 APK。每个游戏的海报画法在 `covergen/src/com/jack/covergen/Covers*.java` 里。在模拟器上生成 PNG 后，缩成 640×360 的 jpg，放进游戏的 `res/drawable-nodpi/banner.jpg`。
- `kitdemo/`：共享角色库和界面库的示例，效果图在 `docs/kit/`。
- `aerialsaver/`：给小米电视用的屏保转接小工具，和游戏无关。
- `docs/`：各个功能的设计文档，例如 `hub-redesign/`、`favorites/`、`grade-filter-design.md`、`update-prompt/`、`english-textbook/`（对应的英语课本 `tvenglish` 已归档）。
- 顶层的 `Body/`、`Flag/`、`HBBot/`、`太阳系/` 等不是 `tv*` 开头的目录，都是空目录残留，不在 git 里，不用理会。

## 约定
- 只做原创游戏：可以参考玩法类型，但不复刻具体的商业游戏，名字、角色、美术、音乐都不能照搬。
- 每个动画都要带缓动。HUD 胶囊宽度固定，数字用等宽字体（`tnum`），数字变化时 HUD 不能左右晃。用户对这两点特别在意。
- 失败文案要鼓励小朋友，不要写「游戏结束」「失败」。不要暴力画面。
- CI（`.github/workflows/release.yml`，macOS runner）：每次 push 到 `main` 都会编译合集包并发 Release。编译脚本里用的是 BSD 的 `sed -i ''`，Linux 上跑不了。
