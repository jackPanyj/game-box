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
  - 例外：需要读音的学习类游戏（英语课本 tvenglish 用过，现已归档）可以把音频放在 `tv<id>/assets/tv<id>/` 下，原因是电视没有朗读引擎。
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

## 9. 共享角色库和界面库（必须用）

角色和界面不要再各画各的，统一用 `common/` 里的三个模板。效果见 `docs/kit/*.png`，示例代码见 `kitdemo/src/com/jack/kitdemo/KitDemoActivity.java`。

- 接入：`sh common/sync-kit.sh tv<id>`，会在游戏源码目录生成 `Toon.java`、`Critter.java`、`Ui.java`。不要手改这三个文件；要改就改 `common/*.java.tmpl`，再跑 `sh common/sync-kit.sh` 同步到所有游戏。
- **小人用 `Toon`**：正面 Q 版小人。
  - 外观字段：`skin hair shirt pants shoes hatColor hairStyle hat skirt shorts`，改完调 `rebuild()`。
  - 画风是「软糖绘本」（`docs/kit/design-src/角色设定集.html`）。可选新外观（默认关）：发型 `HAIR_CURLY` 卷发、`HAIR_PONY` 高马尾、`HAIR_BUNS` 双团子头；`glasses` 眼镜、`freckles` 雀斑、`scarf` + `scarfColor` 围巾、`tieColor` 发圈颜色、`tights` 裙子下的打底裤颜色。
  - 动作 `pose`：`IDLE WALK RUN JUMP FALL HAPPY SAD HURT WAVE SIT THINK SLEEP`。朝向 `face`（1 / -1）。
  - 拿东西：`holding = true; aim = 角度; hand = new Toon.Hand(){...}`，在手的坐标系里画，+x 是手臂伸出去的方向。
  - 每帧 `update(dt)`，画 `draw(canvas, 脚底屏幕x, 脚底屏幕y, 身高像素)`，例如 `kid.draw(c, X(px), Y(py), 220 * s)`。
  - 事件：`land(1)` 落地压扁、`jump(1)` 起跳拉长、`hurt()` 受伤闪白、`poke()` 轻弹一下。
- **小动物、小怪物用 `Critter`**：预设 `cat() bear() bunny() dog() fox() mouse() chick() frog() slime() monster()`，也可以改 `body belly inner accent ears tail legs shape snout whiskers beak wings`。动作用 `Toon` 的常量，用法和 `Toon` 一样。敌人也优先用 `Critter`（换颜色就行），被打败时 `hurt()` 后冒星星消失。
- 不是人也不是动物的东西（车、飞机、坦克、方块、棋子、水果），继续自己画，但要统一风格：
  - 深色描边 `Toon.OUTLINE`，线宽约是物体尺寸的 2%：先用 `FILL_AND_STROKE` 的描边笔画一遍，再填色。
  - 加一层上亮下暗的明暗，再加一小块白色高光。
- **侧面**：`Toon` 和 `Critter` 都有字段 `view`（`VIEW_AUTO` 默认 / `VIEW_FRONT` / `VIEW_SIDE`）。AUTO 下 WALK、RUN、JUMP、FALL 自动画纯侧面（朝 `face` 方向），其它动作画正面；切换带 0.15 秒转身。角色朝镜头走、俯视图里上下走、原地跑跳时，设 `lookFront = true` 保持正面。
- **界面用 `Ui`**：
  - `ui.frame(s, ox, oy, w, h)` 在 `onSizeChanged` 里调用。
  - `ui.sky(c, 上色, 下色)` 画背景，`ui.cloud(...)` 画云。
  - HUD 胶囊：`ui.pill(c, x, y, 固定宽度, 图标, 文字, 颜色, bump)`。
  - 卡片：`ui.beginCard(c, cardT, 宽, 高, 主题色)` 和 `ui.endCard(c)` 之间照常用虚拟坐标画内容。卡片内可以用 `ui.title`、`ui.stars`、`ui.button`、`ui.hints`。
  - 文字：`ui.label` / `ui.center`。
  - 粒子和飘字：`ui.fx.burst / text`，每帧调 `update(dt)` 和 `draw(c)`。
  - 缓动函数：`Ui.outBack` 等，以及 `Ui.approach`。
- 坐标约定：`Ui` 的 x、y 都是 1600×900 虚拟坐标；`Toon`、`Critter` 的 `draw` 收的是屏幕像素。

## 10. 手机当手柄（自动带上，不用写代码）

- 每个游戏里的 `PhonePad.java` 由 `common/PhonePad.java.tmpl` 和 `common/phonepad.html` 生成，由 `KidCare.resume / pause` 自动启动和关闭。**新游戏只要按第 5 节接好 KidCare，就自动支持手机手柄。**不要手改这个文件；要改就改模板，再跑 `sh common/sync-phonepad.sh`（`sh common/sync-kidcare.sh` 也会顺带跑它）。
- 原理：前台游戏在电视上起一个很小的 HTTP + WebSocket 服务（端口 8765）。手机和电视连同一个 Wi-Fi，用手机浏览器打开 `http://电视IP:8765`，就是一个手柄页面（方向键、OK、返回）。按键被转成真正的 `KeyEvent` 交给当前 Activity，所以游戏里照常用 `onKeyDown / onKeyUp` 就行。
- 按住会像遥控器一样连发 repeat：需要按住的操作用 keyDown / keyUp，单次操作忽略 repeat（见第 3 节）。
- 换游戏时服务会重启，手机网页自动重连，网址不变。
- 游戏盒子顶部有「📱 手机手柄」按钮，按 OK 弹出二维码和网址；`Qr.java`（`common/Qr.java.tmpl`）只放在游戏盒子里。
- 每个游戏的 AndroidManifest 里要有 `INTERNET` 权限，`sync-phonepad.sh` 会自动补。
- 局域网里任何人都能打开这个网页控制前台游戏，只发方向键、OK、返回，所以不要往里加敏感操作。

## 11. 封面（游戏盒子里的卡片）

- 封面是 `res/drawable-nodpi/banner.jpg`（640×360），由封面生成器 `covergen/` 画：每个游戏在 `covergen/src/com/jack/covergen/Covers*.java` 里有一段海报画法（主角放大、摆代表性的动作，配主题色和道具，**不写字**，游戏名由盒子显示）。
- 新游戏：在某个 `Covers*.java` 里加一个 `Cover`，然后编译 covergen、装到模拟器生成 PNG（输出在 `/sdcard/Android/data/com.jack.covergen/files/covers/`），缩成 640×360 的 jpg 放进游戏的 `res/drawable-nodpi/banner.jpg`。

## 12. 调参面板（家长边玩边调）

- 每个游戏里的 `Tune.java` 由 `common/Tune.java.tmpl` 生成（`sync-kidcare.sh` 会顺带同步，`KidCare.init` 自动调用 `Tune.init`），不要手改。
- 打开：遥控器「菜单」键（☰）或手机手柄的「选择」键；▲▼ 选、◀▶ 调、OK 恢复默认、返回关闭；值存在本机。
- 接入三处：要调的值用 `Tune.f(...)` / `Tune.i(...)` 取（默认值等于原值，最好是在原值上乘倍数或加减，宝宝模式也能用）；`dispatchKeyEvent` 最前面 `if (Tune.key(e)) return true;`；`onDraw` 最后 `Tune.draw(c, w, h)`，面板打开时 `Tune.isOpen()` 让游戏暂停。每个游戏 3～6 个参数，名字要家长看得懂。
