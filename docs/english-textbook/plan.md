# 英语课本（tvenglish）实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**目标：** 在游戏盒子里加一个跟着人教精通版三年级上册学英语的游戏「英语课本」：6 个单元 × 5 种玩法，单词、短句、中文说明都会读出来。

**架构：**
- 一份内容文件 `content.txt` 是唯一的数据源：TTS 脚本读它生成音频，游戏运行时也读它。
- 纯逻辑放在不依赖 Android 的类里，用普通 Java 测试跑：内容解析、出题、算星、拼词字母池。
- 画面、声音和界面放在 Activity 和几个绘图类里，靠电视截图验收。
- 合集打包脚本新增 assets 支持。

**技术栈：** Java 8、Android SDK 命令行工具（aapt2、javac、d8，不用 Gradle）、Canvas 自绘、SoundPool；离线 TTS 用 Kokoro（Python，英文 + 普通话），音频转 ogg vorbis。

**设计文档：** `docs/english-textbook/design.md`。执行者要和本计划一起读。

## 全局约束
- 遵守 `docs/GAME_GUIDE.md` 全部规范：
  - 1600×900 虚拟坐标、Choreographer、遥控器 + 手柄、所有动画带缓动。
  - KidCare（`common/KidCare.java.tmpl`）、`sh common/sync-kit.sh tvenglish`（Toon、Critter、Ui）、Tune、PhonePad。
  - HUD 胶囊固定宽度、`tnum` 等宽数字。
- 目录 `tvenglish`，包名 `com.jack.tvenglish`，Activity 叫 `EnglishActivity`，中文名「英语课本」。
- Java 8，minSdk 21，targetSdk 28；32 位 Android 9 电视上要流畅。
- 音频是唯一例外：只放在 `tvenglish/assets/tvenglish/` 下面，英文 + 中文合计 ≤ 4.5 MB，合集 APK 增加 ≤ 约 5 MB。
- TTS 只用输出可以自由分发的模型（Kokoro，Apache-2.0；不行再换 Piper 里许可宽松的声音），**不用 macOS 自带声音**。英文用美式、语速稍慢；中文用普通话女声。
- 生成好的音频和生成脚本都提交进仓库。
- 不用课本的插图和人物，图全部自己画。
- 单元 × 玩法的星星存本机，记住上次的单元和玩法。每轮 8 题，按"第一次就答对"的比例给 1～3 颗星（同 tvabc）。
- 宝宝模式：选项 2 个；拼单词先填好首字母。
- 读音不受音乐（▲）和音效（▼）开关影响，一直会读；读音播放时音乐压低。
- commit 用英文；README.md（英文）和 README.zh-CN.md 同步更新。

## 需要重点检查的情况
1. **读音还没播完又按 OK**：先停掉正在播的读音和后面排队的读音，再播新的，不能叠在一起。（任务 6 测）
2. **能画成图的词少于选项数**（Unit 1 只有 boy、girl、dad、Mr、Miss 加场景图）：出题不能死循环，选项不能重复；不够 4 个时降成 3 个或 2 个。（任务 3 测）
3. **多词条目**（ice cream、pencil box、Good morning）：不能进拼单词；在选项里要放得下，字号自动缩小。（任务 3 测，任务 9 截图）
4. **某个 id 没有音频文件**：不崩，只是不出声并打日志；测试保证内容里每个 id 都有对应文件。（任务 5 测）
5. **读音播到一半按返回或切走（onPause）**：读音立即停止，回来后也不会接着念。（任务 6 测）

---

### Task 1: 合集打包支持 assets + 游戏骨架

**文件：**
- 修改：`build-bundle.sh`
- 新建：`tvenglish/`。照 `tvmole/` 复制：`AndroidManifest.xml`、`build.sh`、`res/values/strings.xml`、`res/drawable/icon.xml`、`res/drawable-nodpi/banner.jpg`（先用占位图，任务 11 换掉）、`src/com/jack/tvenglish/EnglishActivity.java`（空白画面 + 暂停卡片即可）、`Sfx.java`、`Music.java`（新写一段原创 8 小节）、KidCare、kit
- 修改：`docs/GAME_GUIDE.md` 第 2 节

**接口：**
- 产出：
  - assets 约定：每个游戏的 `tv<id>/assets/` 下只能有一个文件夹 `tv<id>/`。合集和单装都用同一个路径读，例如 `getAssets().open("tvenglish/content.txt")`，不需要回退逻辑。
  - `build-bundle.sh` 把 `$d/assets/.` 拷进 `$B/assets/`；`aapt2 link` 加 `-A "$B/assets" -0 ogg`（ogg 不压缩，SoundPool 才能用 `openFd` 读）。如果某个游戏的 assets 里有 `$d/` 以外的东西，就报错退出。
  - `tvenglish/build.sh` 的 `aapt2 link` 同样加 `-A assets -0 ogg`。

- [ ] **步骤 1**：放一个测试文件 `tvenglish/assets/tvenglish/hello.txt`，运行 `sh tvenglish/build.sh`。预期：最后一行是 apk 的 `ls` 输出。
- [ ] **步骤 2**：改 `build-bundle.sh`，运行 `sh build-bundle.sh && unzip -l bundle/game-box.apk | grep tvenglish/hello.txt`。预期：能列出 `assets/tvenglish/hello.txt`。
- [ ] **步骤 3**：反向验证。临时放一个 `tvenglish/assets/stray.txt`，运行 `sh build-bundle.sh`。预期：报错退出，提示的路径里有 stray。验证完删掉。
- [ ] **步骤 4**：GAME_GUIDE 第 2 节补一句："例外：需要读音的学习类游戏（目前是 tvenglish）可以把音频放在 `tv<id>/assets/tv<id>/` 下，原因是电视没有朗读引擎。"
- [ ] **步骤 5**：提交：`git add build-bundle.sh tvenglish docs/GAME_GUIDE.md && git commit -m "Bundle: package per-game assets; scaffold tvenglish"`

### Task 2: 内容文件和解析

**文件：**
- 新建：`tvenglish/assets/tvenglish/content.txt`
- 新建：`tvenglish/src/com/jack/tvenglish/Lessons.java`（不依赖 Android，只用 `java.io` / `java.util`）
- 测试：`tvenglish/test/LessonsTest.java`，运行脚本 `tvenglish/test/run.sh`：用 javac 编译 `Lessons.java Quiz.java` 加上测试文件，再用 java 运行，失败时退出码不为 0

**content.txt 格式**（UTF-8，按 Tab 分列，`#` 开头的行是注释）：
```
U	<编号>	<英文单元名>	<中文单元名>	<图标 emoji>
W	<id>	<英文>	<中文>	<标记>	[say=<给 TTS 读的英文>]	[sayzh=<给 TTS 读的中文>]
D	<id>	<中文情境>	<正确答案 id>	<干扰项 id>	[<干扰项 id>]	<场景>
```
- W 行属于它上面最近的 U 行。
- 标记是逗号分隔的，取值：`pic`（能画成图）、`spell`（进拼单词）、`phrase`（短句）、`func`（虚词，只出现在磨耳朵里）。
- id 只能用小写字母、数字和下划线，全书唯一，同时也是图片的 key 和音频文件名。
- D 行的答案和干扰项必须是同一单元里的 W 行 id。场景写成 `<动作>:<道具图 key 或 ->`，动作只能是 `wave give thank greet_morning greet_night birthday intro point eat drink like`。
- 内容：
  - 词表照设计文档第 6 节；短句按 5.2 节，每单元 4～6 个对话，都要写全。
  - `pic` 只给设计文档第 6 节里加粗的词；`spell` 只给其中 3～7 个字母、不含空格的。
  - 容易读错的词要写 `say=`，至少包括：Mr → `Mister.`，Miss → `Miss.`，mum → `Mum.`，cola → `Cola.`；单个单词都加句号，避免读成疑问语调。

**接口：**
- 产出：
  - `final class Lessons { static Lessons parse(InputStream in) throws IOException; List<Unit> units; Item item(String id); }`
  - `final class Unit { int no; String en, zh, icon; List<Item> items; List<Dialog> dialogs; List<Item> pics(); List<Item> spells(); }`
  - `final class Item { String id, en, zh; boolean pic, spell, phrase, func; String sayEn, sayZh; }`（`sayEn` 没写 `say=` 时等于 `en`，`sayZh` 没写 `sayzh=` 时等于 `zh`）
  - `final class Dialog { String id, zh, answer; String[] wrong; String action, prop; }`
  - 解析出错时抛 `IllegalArgumentException("content.txt:<行号>: <原因>")`

- [ ] **步骤 1**：写失败的测试 `LessonsTest`，断言：
  - `units.size()==6`
  - 每个单元 `pics().size()>=4`，`dialogs.size()` 在 4 到 6 之间
  - `item("mr").sayEn.equals("Mister.")`
  - `item("ice_cream").spell==false`
  - 所有 `spell` 词长度在 3 到 7 之间、不含空格
  - 每个 Dialog 的答案和干扰项都能用 `item()` 找到
  - 一段坏输入（D 行引用了不存在的 id）抛出的异常信息里有 `content.txt:`
- [ ] **步骤 2**：运行 `sh tvenglish/test/run.sh`。预期：失败（Lessons 还没写）。
- [ ] **步骤 3**：写 content.txt 和 Lessons.java。
- [ ] **步骤 4**：运行 `sh tvenglish/test/run.sh`。预期：PASS。
- [ ] **步骤 5**：提交：`git commit -m "tvenglish: textbook content and parser"`

### Task 3: 出题、算星、拼词字母池

**文件：**
- 新建：`tvenglish/src/com/jack/tvenglish/Quiz.java`（不依赖 Android）
- 测试：`tvenglish/test/QuizTest.java`（加进 run.sh）

**接口：**
- 消费：任务 2 的 `Lessons / Unit / Item / Dialog`
- 产出：
  - `final class Quiz { static final int LISTEN=0, PICK_WORD=1, SPELL=2, TALK=3, EAR=4; }`
  - `static List<Question> round(Unit u, int mode, boolean baby, Random r)`：返回 8 题。EAR 模式返回本单元全部 `pic` 词和 `phrase`，按顺序，不打乱。
  - `final class Question { Item target; Item[] options; Dialog dialog; char[] letters; }`
    - LISTEN / PICK_WORD：选项从 `pics()` 里取，数量为 `min(baby?2:4, pics().size())`，不重复，必含 target。
    - TALK：`dialog` 有值，选项是答案和干扰项打乱后的 Item。
    - SPELL：`letters` 是 target 的字母打乱后再加 2 个不在词里的小写干扰字母；宝宝模式下首字母另外标记为已填（`Question.prefilled=1`）。
  - `static int stars(int firstTryRight, int total)`：比例 ≥ 0.85 得 3 星，≥ 0.6 得 2 星，否则 1 星。

- [ ] **步骤 1**：写失败的测试，断言：
  - 每个单元每种答题模式，`round().size()==8`
  - 选项不重复、包含 target、数量符合上面的规则
  - 宝宝模式下选项是 2 个
  - Unit 1 也能出完 8 题，不卡住（8 题内 target 可以重复，但相邻两题不能一样）
  - SPELL 的 `letters` 排序后等于"词的字母 + 2 个干扰字母"排序后，干扰字母不在词里
  - `stars(7,8)==3`、`stars(5,8)==2`、`stars(4,8)==1`
  - 同一个 seed 的 Random 出的题完全一样
- [ ] **步骤 2**：运行测试。预期：失败。
- [ ] **步骤 3**：写 Quiz.java。
- [ ] **步骤 4**：运行测试。预期：PASS。
- [ ] **步骤 5**：提交：`git commit -m "tvenglish: question generation and stars"`

### Task 4: TTS 环境和试听样本（⚠️ 要等用户试听）

**文件：**
- 新建：`tvenglish/tools/gen_audio.py`、`tvenglish/tools/README.md`（写清楚怎么装环境、怎么重跑）

**接口：**
- 产出：
  - `python gen_audio.py [--only id1,id2,...] [--out DIR]`，读 `../assets/tvenglish/content.txt`。
  - 每个 W 行生成 `en/<id>.ogg`（读 sayEn）；中文意思生成 `zh/<id>.ogg`（读 sayZh）；每个 D 行生成 `zh/<dialog id>.ogg`（读中文情境）。
  - 另外写 `len.txt`，每行 `<相对路径>\t<毫秒>`，给游戏排队播放用。
  - 格式：单声道 ogg vorbis，22.05 kHz，约 32 kbps；首尾静音裁到 50 ms 以内。
- 环境：
  - 本机 python 是 3.14，Kokoro 可能装不上。用 `brew install uv espeak-ng ffmpeg`，再用 `uv venv -p 3.12 tvenglish/tools/.venv` 建一个 Python 3.12 环境，装 `kokoro` 和 `misaki[zh]`。
  - `.venv` 和模型缓存都不进仓库，在 `.gitignore` 里加上。

- [ ] **步骤 1**：装环境，运行 `python gen_audio.py --only hello,mr,miss,mum,cola,jigsaw,pencil_box,ice_cream,here_you_are,good_morning --out /tmp/claude-501/s/.../samples`（输出到 scratchpad）。预期：生成 10 个英文 + 10 个中文 ogg，外加 1 个对话情境 ogg。
- [ ] **步骤 2**：在 Mac 上用 `afplay` 依次播一遍，确认没有空文件、没有被截断。然后**停下来请用户试听**：把样本的完整路径告诉用户，问声音和发音行不行。用户不满意就换声音、调语速或改 `say=`，重新生成，直到用户说可以。
- [ ] **步骤 3**：提交脚本（这一步不提交音频）：`git commit -m "tvenglish: offline TTS generator"`

### Task 5: 全量生成音频

**文件：**
- 新建：`tvenglish/assets/tvenglish/en/*.ogg`、`zh/*.ogg`、`len.txt`
- 测试：`tvenglish/test/AssetsTest.java`（加进 run.sh）

- [ ] **步骤 1**：写失败的测试，断言：
  - content.txt 里每个 W 行 id 都有 `en/<id>.ogg` 和 `zh/<id>.ogg`，每个 D 行 id 都有 `zh/<id>.ogg`
  - `len.txt` 里每个文件都有时长，且在 200 到 6000 毫秒之间
  - `assets/tvenglish` 目录总大小 ≤ 4.5 MB（4718592 字节）
- [ ] **步骤 2**：运行测试。预期：失败（还没有文件）。
- [ ] **步骤 3**：运行 `python gen_audio.py` 全量生成。
- [ ] **步骤 4**：运行测试。预期：PASS。再随机播 10 个，确认读音和文字对得上。
- [ ] **步骤 5**：提交：`git commit -m "tvenglish: generated English and Mandarin audio"`

### Task 6: 播放读音（Speech）和压低音乐

**文件：**
- 新建：`tvenglish/src/com/jack/tvenglish/Speech.java`
- 修改：`Music.java`，加 `static void duck(boolean on)`：压低时音量乘 0.25，用 0.2 秒缓动过渡

**接口：**
- 产出：
  - `Speech(Context ctx)`
  - `void loadUnit(Unit u)`：预加载这个单元全部 en、zh 和对话音频，释放上一个单元的
  - `void say(String... paths)`：停掉当前的读音和队列，按顺序播放；两段之间间隔 250 ms；开始时调用 `Music.duck(true)`，播完调用 `duck(false)`
  - `void stop()`、`boolean busy()`、`String current()`（当前正在播的路径，给对话高亮选项用）
  - `void release()`
  - 路径形如 `en/kite`、`zh/kite`、`zh/d1_2`，不带前缀和扩展名
  - 时长从 `len.txt` 读，用 Handler 按时长排下一段。文件缺失时跳过并打 `Log.w`
  - 音乐、音效开关都不影响 `say`
  - Activity 的 `onPause` 调用 `stop()`

- [ ] **步骤 1**：在 EnglishActivity 里临时加一个调试画面：按 OK 调用 `say("en/kite","zh/kite","en/kite")`。装到电视：`adb -s 192.168.2.5:5555 install -r tvenglish/tvenglish.apk`，再用 `am start -n com.jack.tvenglish/.EnglishActivity` 启动。
- [ ] **步骤 2**：在电视上检查：
  - 按 OK 后 0.3 秒内出声，三段按顺序播完
  - 连按 OK，读音不叠（检查点 1）
  - 播放中按 HOME 再回来，不会接着念（检查点 5）
  - 音乐在读音期间变小
- [ ] **步骤 3**：去掉调试画面，提交：`git commit -m "tvenglish: speech queue with music ducking"`

### Task 7: 单词图（Unit 1～3）

**文件：**
- 新建：`tvenglish/src/com/jack/tvenglish/Pics.java`

**接口：**
- 产出：
  - `static void draw(Canvas c, String key, float cx, float cy, float size)`：在中心 (cx, cy)、边长 size 的方框里画出这个词。
  - 不认识的 key 画一个问号卡片，并打 `Log.w`。
- 风格：深色描边 `Toon.OUTLINE`（线宽约为尺寸的 2%）+ 上亮下暗 + 一小块高光。人物用 `Toon`，猫和狗用 `Critter`。苹果、香蕉等可以参考或复制 `tvword/Things.java` 的画法。
- 时间场景（Good morning 等）不在这里画，归任务 10 的场景。
- 加一个画廊调试模式：启动 intent 带 `gallery=true` 时，网格显示全部 pic 图和 key，◀▶ 翻页。

- [ ] **步骤 1**：画完 Unit 1～3 所有 `pic` 词。
- [ ] **步骤 2**：在电视上用画廊模式截图（`am start -n com.jack.tvenglish/.EnglishActivity --ez gallery true`，`adb exec-out screencap -p`），每张都能认出是什么，没有问号卡片。
- [ ] **步骤 3**：提交：`git commit -m "tvenglish: pictures for units 1-3"`

### Task 8: 单词图（Unit 4～6）

和任务 7 一样，画 Unit 4～6 的 `pic` 词：
- 五官：一个大 `Toon` 头，高亮对应部位。
- long / short / big / small / tall：画成一对对比图，答案那一个用高亮框标出来。

- [ ] **步骤 1**：画完 Unit 4～6 所有 `pic` 词。
- [ ] **步骤 2**：画廊截图，全部 pic 词都能认出来，没有问号卡片。
- [ ] **步骤 3**：提交：`git commit -m "tvenglish: pictures for units 4-6"`

### Task 9: 主流程和三种玩法（听音选图、看图选词、磨耳朵）

**文件：**
- 修改：`EnglishActivity.java`

**接口：**
- 消费：`Lessons.parse`、`Quiz.round / stars`、`Speech`、`Pics.draw`
- 画面状态：`UNIT_CARD → MODE_CARD → PLAY → RESULT_CARD`，加上暂停卡片。
- 存档（`getSharedPreferences("english")`）：
  - `unit`、`mode`：上次选的单元和玩法
  - `star_<单元>_<玩法>`：最好成绩；宝宝模式的 key 后面加 `_baby`
- 按键：
  - 单元卡片：◀▶ 选单元，OK 进入。
  - 玩法卡片：◀▶ 选玩法，OK 开始，返回回单元卡片。
  - 答题：◀▶ 选项，OK 确定，▲ 再听一遍。
  - 磨耳朵：◀▶ 翻，OK 暂停 / 继续。
- 动画：卡片升起用 easeOutBack；答对时图片挤压回弹并冒星星（`ui.fx.burst`）；答错时晃一下，再读一遍正确答案。

- [ ] **步骤 1**：写完上面这些。选项文字放不下时自动缩小字号（检查点 3）。
- [ ] **步骤 2**：装到电视，截图检查：
  - 单元卡片、玩法卡片
  - 听音选图答对和答错各一次
  - 看图选词里含 `ice cream` 的选项
  - 磨耳朵自动翻页
  - 一轮结束的星星
  - 退出再进入后，记住了单元和玩法
- [ ] **步骤 3**：提交：`git commit -m "tvenglish: unit/mode menus, listen, pick-word and ear modes"`

### Task 10: 拼单词和小对话

**文件：**
- 修改：`EnglishActivity.java`
- 新建：`tvenglish/src/com/jack/tvenglish/Scenes.java`

**接口：**
- `Scenes`：`static void draw(Canvas c, String action, String prop, float t, float cx, float cy, float w, float h)`
  - 画两个 `Toon` 小人和道具（道具用 `Pics.draw`），`t` 是动作开始后过去的秒数。
  - 每种 action 有自己的静止姿势和"答对后"的动作（挥手、递东西、鞠躬、吹蜡烛……）。`greet_morning`、`greet_night` 的背景是太阳升起或月亮。
  - 场景表达不了的情境，靠中文读音补足。
- 拼单词：
  - 上面是图，中间是空格，下面一排字母块。◀▶ 选，OK 放进空格。
  - 放对了：字母块飞进空格（easeOutCubic）。放错了：字母块晃一下回原位。
  - 拼完读整词，冒星星。宝宝模式首字母已经填好。
- 小对话：
  - 进题时 `say("zh/<dialog id>", 每个选项的 "en/<id>")`，正在读的选项高亮（用 `Speech.current()`）。
  - 选对后场景播放动作，同时读这句话。

- [ ] **步骤 1**：写完上面这些。
- [ ] **步骤 2**：电视截图检查：
  - 拼单词：放对和放错各一次；宝宝模式首字母已填
  - 小对话：读音时选项高亮跟着走；选对后场景动起来
  - 每个单元至少抽一个对话
- [ ] **步骤 3**：提交：`git commit -m "tvenglish: spelling and dialog modes"`

### Task 11: 接入盒子、封面、README

**文件：**
- 修改：`tvgames/src/com/jack/tvgames/HubActivity.java`：
  - 在「学习启蒙」分类里、`tvword` 后面加一项：`new Game("com.jack.tvenglish", ".EnglishActivity", "英语课本", "跟着课本学英语，单词和对话都会读")`
  - `GRADE_TABLE` 里加 `english 3-5`（键名去掉 tv 前缀，和现有条目一样）
- 修改：`covergen/src/com/jack/covergen/CoversG.java`：加一张封面（小人举着单词卡，旁边有字母和音符，不写字）
- 修改：`tvenglish/res/drawable-nodpi/banner.jpg`（640×360，由 covergen 生成）
- 修改：README.md、README.zh-CN.md：游戏列表里加上这个游戏；安装说明处提一句它带离线读音

- [ ] **步骤 1**：生成封面。编译 covergen，装到电视或模拟器运行，取回 PNG，用 `sips -z 360 640` 缩小后转成 jpg 放好。
- [ ] **步骤 2**：运行 `sh build-bundle.sh`，装合集到电视。截图检查：「学习启蒙」里能看到封面和名字；家长设置选一年级时，推荐页里有它；选大班时没有。
- [ ] **步骤 3**：提交：`git commit -m "Hub: add textbook English game; cover and READMEs"`

### Task 12: 整体验收和推送

- [ ] **步骤 1**：运行 `sh tvenglish/test/run.sh`。预期：全部 PASS。
- [ ] **步骤 2**：在电视上用合集包逐项过设计文档第 7 节的验收：
  - 6 个单元 × 5 种玩法各玩一轮
  - 抽查读音（每单元英文至少 5 个、中文至少 3 个）
  - 关掉音乐后读音照常播
  - 宝宝模式
  - 返回键两级行为
  - 抽查 3 个其他游戏能打开、能玩
- [ ] **步骤 3**：对比合集 APK 大小：现在约 8 MB，增加不超过约 5 MB。
- [ ] **步骤 4**：把电视上为测试改过的状态恢复原样（盒子的年级、宝宝模式等），推送：`git push`（会自动发一个新版本）。
