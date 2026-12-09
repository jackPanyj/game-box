# 宣传片 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 做一条约 55 秒的 B 站横屏宣传片，让家长觉得孩子也能玩：片头角色 → 封面墙 → 7 段真实游戏录屏 → 3 张家长卖点卡 → 结尾卡；同时出两张封面图和一份简介文案。

**Architecture:** 时间线、字幕、录屏用的按键序列都写在 `promo/storyboard.py` 一个文件里。配乐（`music.py`）、录屏（`record.py`）、逐帧渲染（`render.py`）三个脚本都从它读数据。逐帧渲染用 Pillow 画好每一帧，再通过管道交给 ffmpeg 编码；录屏片段也由 ffmpeg 解码成帧送进 Pillow，这样整条片子的缓动、字幕、转场都在同一套代码里处理。

**Tech Stack:** Python 3 + Pillow（装在 `promo/.venv`，不进 git）；ffmpeg 8.1（libx264、aac）；adb + 模拟器 `emulator-5554`（AVD `tvgames_test`，1920×1080，已经是 root）；python 标准库 `unittest` / `wave`。

**Spec:** `docs/superpowers/specs/2026-12-10-promo-video-design.md`

## Global Constraints

- 成片 1920×1080，30fps，H.264（yuv420p）+ AAC，总长 45～60 秒。
- 字幕字体只用 `common/font/wenkai.ttf`；字幕里每个字都必须在字库里。
- 每条字幕（每一行）不超过 12 个字（汉字、字母、数字、标点都算一个字，空格不算）。
- B 站安全区：主要字幕不能进入画面顶部 15%（y < 162）和底部 10%（y > 972）。
- 所有入场、出场、移动都要带缓动（easeOutCubic / easeOutBack / easeInOutCubic），不能匀速，也不能一下跳过去。
- 画面里不放网址；结尾卡写「下载地址和安装方法见简介」。
- 录屏只用合集包 `bundle/game-box.apk`，画面风格为手绘插画（Intent extra `kid_art=true`）。
- 只用原创合成的音乐；不出现真人素材；不写「专家推荐」「提升智力」这类说法。
- 视频和中间产物放在 `promo/out/`（已经被 `.gitignore` 里的 `out/` 规则忽略），`promo/.venv/` 要加进 `.gitignore`。
- 不运行 `common/ship.sh`，不推送；要不要提交，等用户看过成片再说。

## Review Focus

1. **字库缺字**：哪怕只缺一个字，画面上就会出方框。→ Task 1 的 `test_font_covers_all_text`。
2. **字幕掉进 B 站被遮挡的区域**：例如录屏段左上角的分类胶囊被弹幕盖住。→ Task 1 的 `test_text_boxes_in_safe_area`。
3. **录屏画面不对**：录成了简笔风格、录到加载黑屏或系统弹窗、录屏帧率很低导致画面卡顿。→ Task 3 的抽帧检查和 `test_clips_probe`。
4. **音乐和画面不同步**：配乐比片子短会断掉，比片子长会被截断；结尾卡出现时音乐不收尾。→ Task 2 的 `test_music_length_matches_timeline`。
5. **成片参数不合规**：分辨率、帧率、编码或总时长不对，上传 B 站会被二次压缩甚至被拒。→ Task 4 的 `test_final_probe`。

---

### Task 1: 时间线和字幕数据 + 校验测试

**Files:**
- Create: `promo/storyboard.py`
- Create: `promo/test_promo.py`
- Create: `promo/README.md`（写清楚怎么重新生成成片：建 venv、录屏、渲染、跑测试）
- Modify: `.gitignore`（加 `promo/.venv/`）

**Interfaces:**
- Produces（`promo/storyboard.py`）：
  - 常量 `W = 1920`、`H = 1080`、`FPS = 30`、`SAFE_TOP = 162`、`SAFE_BOTTOM = 972`、`FONT = <仓库根>/common/font/wenkai.ttf`、`ROOT`（仓库根目录）、`OUT = ROOT/promo/out`。
  - `@dataclass Clip(game: str, activity: str, caption: str, keys: list[tuple[float, str]], trim: float = 2.0)`：`keys` 的每一项是（启动后第几秒，keycode 或 keycode 序列），`trim` 是成片从这段录屏的第几秒开始截取。
  - `@dataclass Segment(kind: str, dur: float, lines: list[str], clip: Clip | None = None)`，其中 `kind` 取 `"title" | "wall" | "clip" | "card" | "end"`。
  - `TIMELINE: list[Segment]`；`total_duration() -> float`；`all_text() -> list[str]`（时间线里所有字幕行）。
  - `XFADE = 0.4`：相邻两段之间的交叉转场时长（秒），转场时间计入前一段的 `dur`。
- 时间线内容（字幕必须完全照抄）：

| kind | dur | lines | 说明 |
| --- | --- | --- | --- |
| title | 4.0 | 「给孩子的电视小游戏」 | |
| wall | 6.0 | 「74 个小游戏」「一个 App 全装下」 | |
| clip × 7 | 各 3.5 | 见下 | |
| card | 4.0 | 「遥控器就能玩」「手机也能当手柄」 | |
| card | 4.0 | 「宝宝模式」「玩久了提醒休息」 | |
| card | 4.0 | 「按年级推荐」「免费 没有广告」 | |
| end | 8.0 | 「小游戏 · 安卓电视」「下载地址和安装方法见简介」 | 第二行 12 个字，正好卡在上限 |

  录屏段，按顺序：

| game | activity | caption |
| --- | --- | --- |
| tvhanzi | .HanziActivity | 看图认汉字 |
| tvanimal | .AnimalActivity | 认识小动物 |
| tvsafe | .SafeActivity | 安全小常识 |
| tvpet | .PetActivity | 照顾小宠物 |
| tvpiano | .PianoActivity | 弹琴学音乐 |
| tvhop | .HopActivity | 跑跳闯关 |
| tvcarrot | .CarrotActivity | 和爸妈一起玩 |

  按这个时间线，总长 = 4 + 6 + 7×3.5 + 12 + 8 = 54.5 秒。
  `keys` 先填一个占位序列：`[(1.5, "23")]`（23 = DPAD_CENTER，用来关掉开始卡片），真正的序列在 Task 3 里边录边调。

- [ ] **Step 1：写测试 `promo/test_promo.py`**

```python
class StoryboardTest(unittest.TestCase):
    def test_total_duration(self):          # 45 <= total_duration() <= 60
    def test_line_length(self):              # 每一行去掉空格后 len <= 12
    def test_font_covers_all_text(self):     # all_text() 里每个非空白字符的码位都在 storyboard.font_codepoints() 里
    def test_clip_count(self):               # kind=="clip" 的段正好 7 个，game 没有重复
    def test_text_boxes_in_safe_area(self):  # 调 render.text_boxes(seg) 拿每段文字的外框 (x0, y0, x1, y1)，
                                             # 要求 SAFE_TOP <= y0 且 y1 <= SAFE_BOTTOM；在 Task 4 实现 render 之前先 skip
```

  `storyboard.font_codepoints() -> set[int]`：用 `struct` 直接解析 TTF 的 `cmap` 表（format 4 和 12），返回字库里所有码位。不要用「画出来的宽度」来判断有没有缺字，那种方法不可靠。

- [ ] **Step 2：跑测试，确认失败**

  命令：`promo/.venv/bin/python -m unittest promo/test_promo.py -v`
  预期：报 ImportError（`storyboard` 还不存在）。

- [ ] **Step 3：建 venv（`python3 -m venv promo/.venv && promo/.venv/bin/pip install pillow`），实现 `storyboard.py`，把 `promo/.venv/` 加进 `.gitignore`**

- [ ] **Step 4：再跑测试，除 `test_text_boxes_in_safe_area`（skip）之外全部通过**

---

### Task 2: 配乐

**Files:**
- Create: `promo/music.py`
- Modify: `promo/test_promo.py`（加 `MusicTest`）

**Interfaces:**
- Consumes：`storyboard.total_duration()`、`storyboard.TIMELINE`（用来算结尾卡从第几秒开始）。
- Produces：`music.render(path: Path, seconds: float, sr: int = 44100) -> None`，写出 16-bit 立体声 WAV；`python promo/music.py` 生成 `promo/out/music.wav`。

  具体要求：原创的 8 小节循环，115 BPM，C 大调，轻快、温和。由旋律（方波或三角波，带包络）、低音（正弦波）、轻鼓（底鼓用正弦波下滑合成，沙锤用滤过的噪声）组成；和弦走向不要用游戏里已有的套路，旋律自己写。结尾卡开始的那一拍落一个主和弦并延音，最后 1.5 秒淡出。峰值不超过 -1 dBFS。

- [ ] **Step 1：写测试**

```python
class MusicTest(unittest.TestCase):
    def test_music_length_matches_timeline(self):  # 生成到临时目录，wave 读出时长，和 total_duration() 相差 <= 0.05 秒
    def test_music_not_clipping(self):             # 最大采样绝对值 <= 0.891 * 32767（即 -1 dBFS）
    def test_music_ends_quiet(self):               # 最后 0.2 秒的 RMS < 全曲 RMS 的 10%
```

- [ ] **Step 2：跑测试，确认失败**（ImportError）
- [ ] **Step 3：实现 `music.py`**
- [ ] **Step 4：跑测试，确认通过；运行 `python promo/music.py` 生成 `promo/out/music.wav`，供用户试听**

---

### Task 3: 录屏

**Files:**
- Create: `promo/record.py`
- Modify: `promo/storyboard.py`（把每个 Clip 的 `keys`、`trim` 调成实际能用的值）
- Modify: `promo/test_promo.py`（加 `test_clips_probe`）

**Interfaces:**
- Consumes：`storyboard.TIMELINE` 里的 `Clip`。
- Produces：`promo/out/clips/<game>.mp4`，每段 1920×1080，长度不少于 `trim + 3.5 + XFADE` 秒；`python promo/record.py [game ...]` 不带参数时录全部，带参数时只录指定的游戏。

  流程：
  1. `sh build-bundle.sh`，然后 `adb -s emulator-5554 install -r bundle/game-box.apk`。只在 APK 比已安装的版本新时才装，用 `record.py --install` 显式触发。
  2. 每个游戏依次执行：
     - `adb shell am force-stop com.jack.tvgames`；
     - `adb shell am start -n com.jack.tvgames/com.jack.<game>.<Activity> --ez kid_art true`（模拟器已经是 root，所以能直接启动不对外导出的 Activity）；
     - 等 1 秒，后台启动 `adb shell screenrecord --size 1920x1080 --bit-rate 12000000 --time-limit <trim+5> /sdcard/promo_<game>.mp4`；
     - 按 `keys` 的时间点执行 `adb shell input keyevent <code>`；
     - 等录屏结束后 `adb pull`，再删掉手机上的文件。
  3. 录完后用 `ffmpeg -ss <trim+1.75> -frames:v 1` 每段抽一帧，存到 `promo/out/clips/<game>.png`，供人工和 agent 检查。

  调按键序列时：先用 `adb shell screencap` 看开始卡片，再试按键，**按 GAME_GUIDE 里的操作约定来**（方向键、OK 键 23、方向键 19/20/21/22）。`trim` 要选画面最生动的 3.5 秒，避开加载、黑屏和说明卡片。拔萝卜要双人：如果遥控器一个人凑不出好看的双人画面，就在 storyboard 里换成 `tvquiz`（.QuizActivity，答题擂台），字幕不变。

- [ ] **Step 1：写测试 `test_clips_probe`**：每个 clip 文件都存在；用 ffprobe 检查宽 1920、高 1080，时长 >= trim + 3.5 + XFADE，平均帧率 >= 24（screenrecord 是可变帧率，画面静止时帧率会下降，所以要专门检查）。
- [ ] **Step 2：跑测试，确认失败**（文件不存在）
- [ ] **Step 3：实现 `record.py`，先录一个 `tvhanzi`，看抽出来的帧，确认是手绘画面，而且在游戏进行中**
- [ ] **Step 4：逐个录其余 6 个，边看抽帧边调 `keys` 和 `trim`**
- [ ] **Step 5：跑测试，确认通过；用 Read 打开 7 张抽帧，逐张确认：画面是手绘风格、没有系统弹窗、没有黑屏、能看出孩子在做什么**

---

### Task 4: 渲染和合成

**Files:**
- Create: `promo/render.py`
- Modify: `promo/test_promo.py`（去掉 `test_text_boxes_in_safe_area` 的 skip，再加 `test_final_probe`）

**Interfaces:**
- Consumes：`storyboard.*`、`promo/out/music.wav`、`promo/out/clips/*.mp4`、`tv*/res/drawable-nodpi/banner.jpg`（74 张）、`common/chr/*.webp` 和 `common/chr/index.txt`。
- Produces：
  - `render.text_boxes(seg: Segment) -> list[tuple[int, int, int, int]]`：一段里每行文字的外框，测试和渲染共用同一套布局函数。
  - `render.frame(seg: Segment, t: float, ctx) -> PIL.Image`：渲染这一段在第 t 秒的画面，`ctx` 里放缓存好的素材。
  - `python promo/render.py` 输出 `promo/out/promo.mp4`、`promo/out/cover.jpg`（1920×1080）、`promo/out/cover_bili.jpg`（1146×717，按 B 站上传页的推荐比例；发布前以上传页的提示为准）。

  各段画面：
  - **title**：暖色渐变背景。5～6 个手绘角色（从 `chr` 里挑不同外观的第 1 号姿势，也就是「欢呼」）依次用 easeOutBack 从下方弹出，排成一排；标题用 easeOutBack 缩放出现。字号 96px，白字深色描边（`stroke_width=6`）。
  - **wall**：4 排海报（每张 384×216，留 24px 间距），奇数排往左、偶数排往右，用 easeInOutCubic 横向滚动；最后 1.5 秒推近到正中间那张。两行字幕放在半透明圆角底上，位于画面中间偏下。
  - **clip**：录屏缩放到 1536×864，居中，加 24px 圆角和柔和阴影，背景是和 title 同色系的渐变。左上角的分类胶囊（64px 字）放在 y >= 190 的位置，入场时从左边 easeOutCubic 滑进来。截取录屏的 `[trim, trim + dur]` 这一段。
  - **card**：每张卡配 1 张相关海报（第一张配钢琴或宠物，第二张配宠物，第三张配汉字或动物）和 1 个手绘角色。两行字从下往上依次用 easeOutBack 升入，字号 80px / 64px。
  - **end**：第一行 96px，第二行 64px；3 个角色挥手（左右摆动加轻微上下弹跳，用 sin 做缓动），停留到最后。
  - **转场**：相邻两段在 `XFADE` 秒内做交叉淡化（easeInOutCubic 混合）。

  编码：用 Pillow 逐帧生成 RGB 原始数据，经管道交给 `ffmpeg -f rawvideo -pix_fmt rgb24 -s 1920x1080 -r 30 -i - -i music.wav -c:v libx264 -pix_fmt yuv420p -crf 18 -preset medium -c:a aac -b:a 192k -shortest -movflags +faststart promo.mp4`。录屏片段用 `ffmpeg -ss trim -t dur -i clip -f rawvideo -pix_fmt rgb24 -r 30 -` 解码，逐帧读进来。
  封面 `cover.jpg`：取 wall 段推近完成那一帧（第 9.5 秒左右），叠上大标题「给孩子的电视小游戏」；`cover_bili.jpg` 由它居中裁成 1146×717。

- [ ] **Step 1：写测试**：`test_text_boxes_in_safe_area`（去掉 skip，覆盖所有段）；`test_final_probe`（ffprobe 检查 promo.mp4：h264、yuv420p、1920×1080、帧率 30/1、有 aac 音轨，时长和 `total_duration()` 相差 <= 0.2 秒）；`test_covers`（两张封面存在，尺寸正确）。
- [ ] **Step 2：跑测试，确认失败**
- [ ] **Step 3：实现 `render.py`。先加一个 `--preview <秒数>` 参数，只导出某一秒的单帧 PNG，每种段各导一帧，用 Read 看过布局再全量渲染**
- [ ] **Step 4：全量渲染，跑测试，确认全部通过**
- [ ] **Step 5：人工抽查：在每段中点和每个转场中点各导出一帧（大约 17 张），逐张看字幕是否清楚、是否在安全区里、缓动是否自然（看入场过程中的帧），画面上有没有方框字**

---

### Task 5: 简介文案

**Files:**
- Create: `promo/description.md`

  内容（照设计文档）：一两句写给家长的介绍；下载地址 `https://github.com/jackPanyj/game-box/releases`，说明下载最新的 `game-box.apk`（约 27 MB）；安装步骤：1）拷到 U 盘；2）在电视设置里打开「允许安装未知来源应用」（不同品牌叫法不同）；3）用文件管理器打开 U 盘里的 APK 安装；会用电脑的家长也可以用 adb 安装，附上 README 里的那条命令。文件开头用一行注释提醒：U 盘安装还没有实测，发布前要验证。不写没有依据的说法。

- [ ] **Step 1：写好后检查：每个说法都能在 README 或代码里找到依据（年级推荐、宝宝模式、休息提醒、手机手柄、免费没有广告）**

---

## 完成标准

- `promo/.venv/bin/python -m unittest promo/test_promo.py -v` 全部通过。
- `promo/out/promo.mp4`、`cover.jpg`、`cover_bili.jpg` 都已生成，抽帧检查也都看过。
- 把成片和封面发给用户看（SendUserFile）。提交到 git（脚本、测试、README、description、spec、plan），以及推送，都等用户确认后再做。
