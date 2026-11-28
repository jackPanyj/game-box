# 做一个新游戏：规范

给家里小朋友在安卓电视上玩的游戏合集。每个游戏是一个独立的小 APK，从游戏盒子 `tvgames` 进入。新游戏一律照下面的规范做。

## 0. 原创

可以参考 90、00、10 年代游戏的**玩法类型**，比如泡泡射击、迷宫追逐、横版跳跃、挖矿抓宝、车道防守。但**不能复刻具体的游戏**：名字、角色、美术风格、关卡布局、音乐都要自己设计。游戏名用中文的通用描述，例如「泡泡射击」「挖宝矿工」，不要用任何商业游戏的名字或角色。

## 1. 目录和命名

- 目录 `tv<id>`，包名 `com.jack.tv<id>`，Activity 叫 `<Name>Activity`。`<id>` 用小写英文，例如 `tvbubble`、`com.jack.tvbubble`、`BubbleActivity`。
- 照着 `tvmole/` 复制一份再改：
  - `AndroidManifest.xml`：Activity 设 `exported="true"`，只带 MAIN action，**不带 LAUNCHER / LEANBACK_LAUNCHER 分类**，因为游戏只从盒子进入。
  - `build.sh`：把里面的 `tvmole` 换成新 id。
  - `res/values/strings.xml`：`app_name` 填中文名。
  - `res/drawable/banner.xml`：320×180 矢量图，自己画，盒子卡片上显示的就是它。
  - `res/drawable/icon.xml`：96×96 矢量图。
  - `src/com/jack/tv<id>/`：放 `<Name>Activity.java`、`Sfx.java`、`Music.java`，再加 `KidCare.java`（见第 5 节）。
- 不用 Gradle，不加任何依赖。Java 8 语法，minSdk 21，targetSdk 28。要能在 32 位 Android 9 电视上流畅运行。

## 2. 画面和循环

- 一律用 Canvas 自己画：图形、emoji、文字都行。不放图片和音频文件。
- emoji 只用 Android 9 也支持的老 emoji，避免 Emoji 12 以后新增的。
- 坐标用 1600×900 的虚拟画布，按屏幕等比缩放。参考 `tvmole` 里的 `X()` / `Y()` / `s` 写法。
- 用 `Choreographer` 帧循环，按真实 dt 推进。`onPause` 时调用 `onLeave()`：游戏进入暂停、停掉帧循环和音乐；`onResume` 时调用 `onReturn()`。
- 画渐变背景前，**一定要先 `paint.setColor(Color.WHITE)` 再 `setShader`**。否则上一帧残留的透明度会让背景变暗。
- 每帧的代码尽量少 new 对象：粒子、飘字这类用对象池或 ArrayList 复用。

## 3. 操作（遥控器 + 手柄）

- 方向键移动，OK 是确认或动作。
- 返回、ESC、手柄 B、Start：游戏中打开暂停卡片；在卡片上再按一次返回就退出。
- 手柄的 HAT 和左摇杆映射成方向键，照抄 `tvmole` 的 `dispatchGenericMotionEvent`。
- 卡片（开始、暂停、结算）上：▲ 开关音乐，▼ 开关音效，设置存在 SharedPreferences 里；◀ ▶ 用来选关、选模式或选菜单项。
- 没有触屏。遥控器上按住键会连发 repeat 事件：需要按住才有意义的操作（比如移动、加速）用 keyDown / keyUp 记录按住状态；单次的操作要忽略 repeat。
- 双人游戏：遥控器给 1P，手柄给 2P；也可以两人轮流。

## 4. 动画：一律带缓动

用户明确要求每个动画都有缓动，不要匀速，也不要一下子跳过去。

- 准备好这几个函数：`easeOutCubic`、`easeInOutCubic`、`easeOutBack`、`easeInCubic`，需要时再加 bounce。
- 卡片：用 `cardT` 计时，0.35～0.4 秒从 0 到 1；每次卡片出现都清零。遮罩淡入，卡片从下面升上来，同时用 easeOutBack 从 0.6 倍放大到 1 倍。参考 `tvdino` 的 `drawCard`。
- 移动：用速度缓动（按住加速、松开滑一小段停下）或者插值滑动，不要一格一格地跳。
- 命中、得分、落地：挤压回弹（压扁再弹回）；粒子要淡出；飘字先 easeOutBack 弹出，再 easeOutCubic 上浮，最后淡出。
- 分数：`shownScore` 滚动追到实际分数；变化时轻弹一下，幅度不超过 1.08。
- **HUD 胶囊固定宽度**：宽度按最长的样子算，比如「得分 88888」；文字用 `text.setFontFeatureSettings("tnum")` 等宽数字，并且靠左。数字变化时 HUD 绝对不能左右晃，用户特别在意这一点。

## 5. 家长设置：KidCare

- 生成 `KidCare.java`：`sed "s/__PKG__/com.jack.tv<id>/" common/KidCare.java.tmpl > tv<id>/src/com/jack/tv<id>/KidCare.java`。不要手改这个文件。
- 在 Activity 里接上三处：
  - `onCreate` 的 `super.onCreate` 后面加 `KidCare.init(this);`
  - `onResume` 里加 `KidCare.resume(this);`
  - `onPause` 里加 `KidCare.pause();`
- `KidCare.baby()` 为 true 时是宝宝模式，面向 3～5 岁。要做到：
  - 更慢、更宽容、命更多，不会一下子就输。
  - 宝宝模式的最高分单独存，key 后面加 `_baby`。
  - HUD 上显示一个「👶 宝宝模式」小胶囊。

## 6. 对小朋友友好

- 字要少、要大。说明能用图标和示范动画就不用文字。
- 失败文案要鼓励，比如「差一点点！」「真棒，按 OK 再来一次吧！」，不要写「游戏结束」「失败」。
- 节奏不要太快，第一关一定要简单，难度慢慢往上加。
- 有关卡的游戏：在开始卡片上用 ◀ ▶ 选择已经解锁的关，进度、最高分、星星都存在本机。
- 不要有暴力血腥的画面：敌人被打败就冒星星、消失。

## 7. 声音

- `Sfx.java`：参考 `tvmole`，用 AudioTrack MODE_STATIC 播放代码合成的音效。音量要轻，不要刺耳。
- `Music.java`：自己写一段原创的 8 小节循环曲子，旋律加低音。和弦走向和音符要和其他游戏不一样，节奏贴合游戏的气氛。

## 8. 编译和自测

- 在仓库根目录跑 `sh tv<id>/build.sh`，必须编译通过：输出的最后一行是 apk 的 `ls` 结果。
- 逻辑复杂的游戏（棋类 AI、消除、物理碰撞），先用一段纯 Java 或 python 的模拟测试把逻辑跑一遍。
- 不要运行 adb，不要动模拟器和电视，不要改其他游戏的目录，不要改 `tvgames`（游戏盒子），不要 commit。这些由总负责的 agent 统一做。
