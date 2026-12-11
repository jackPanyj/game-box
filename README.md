# TV Mini Games

English | [简体中文](README.zh-CN.md)

80 small games for kids, made for Android TV. Everything is drawn with Canvas, and all graphics, sound effects and background music are generated in code. There are no image assets, so each game's APK is only 20–30 KB. The in-game text is in Chinese. You play with the TV remote or a gamepad, and every animation is eased.

## Promo video

[![Promo video cover, click to watch](docs/promo/cover.jpg)](docs/promo/promo.mp4)

Click the image to watch the 55-second promo ([docs/promo/promo.mp4](docs/promo/promo.mp4), 720p, Chinese captions). The gameplay was recorded on an emulator and the music is synthesized in code. [`promo/README.md`](promo/README.md) explains how to regenerate it; the Bilibili description is in [`promo/description.md`](promo/description.md).

## Phone as a gamepad

Put the phone on the same Wi-Fi as the TV. At the top of the game box, pick "📱 手机手柄" (phone gamepad) and press OK. Scan the QR code with the phone, or type the URL shown into a browser. The phone becomes a gamepad with a D-pad, OK and Back, and it works in every game. No app to install. A tablet such as an iPad works the same way.

## Archived games

On 2026-11-29 the collection was trimmed: 59 games that repeated other games, didn't suit kids or were too hard were moved to `archive/`. They are no longer built and don't appear in the game box, but their code is kept. To bring one back, run `git mv archive/tv<id> .` and add it back to the game list in `tvgames`. On 2026-12-07 ten of them that already had poster covers came back: 2048, sudoku, Chinese chess, reversi, tower of Hanoi, light mirrors, bomb kid, pinball, kart race and sports day (`docs/favorites/design.md`). On 2026-12-10 English textbook `tvenglish` was archived too, to keep its 2.7 MB of voice recordings out of the bundle. On 2026-12-11 six more came back, closest to what the kids play most (step-by-step movement and multiple choice): ice slide, patterns, who lives where, compare, measure words & opposites and monster pals, with newly drawn covers.

## Game box

`tvgames` (小游戏) is the only entry shown on the TV home screen. The other 80 games are hidden from the launcher and are opened from the box. The box has a menu on the left, Apple TV style: ⭐ Recommended, ❤️ My favorites (once something is favorited), the 9 categories, 📱 Phone gamepad and ⚙️ Parent settings. The right side shows the selected group as a 4-column grid. The categories are:

| Category | Count | Games |
| --- | --- | --- |
| 🏃 Run & jump | 11 | Dino run `tvdino`, Hop adventure `tvhop`, Snowball hero `tvsnow`, Flappy bird `tvflap`, Three-lane runner `tvlane`, Duck crossing `tvcross`, Maze muncher `tvmaze`, Bomb kid `tvbomb`, Kart race `tvracer`, Sports day `tvsprint`, Monster pals `tvmonster` |
| 👫 Two players | 16 | The new Quiz arena `tvquiz` and Carrot pulling race `tvcarrot`, plus the two-player modes of penalty kicks, basketball, whack-a-mole, hop adventure, bubble squad, snowball hero, tank defense, gomoku, ludo, bomb kid, kart race, sports day, reversi and Chinese chess (these also appear in their own categories) |
| 🎯 Aim & shoot | 8 | Bubble squad `tvrungun`, Star fighter `tvshooter`, Tank defense `tvtank`, Garden defense `tvgarden`, Whack-a-mole `tvmole`, Penalty kicks `tvpenalty`, Basketball `tvhoop`, Pinball `tvpinball` |
| 🧩 Match & puzzle | 5 | Match three `tvmatch`, Bubble shooter `tvbubble`, Falling blocks `tvblocks`, Snake `tvsnake`, 2048 `tv2048` |
| 🧠 Brain teasers | 13 | Rolling ball `tvroll`, Robot coding `tvrobot`, Tangram `tvtangram`, One-stroke drawing `tvoneline`, Color sort `tvsort`, Simon says `tvsimon`, Memory cards `tvmemory`, Sudoku `tvsudoku`, Tower of Hanoi `tvhanoi`, Light mirrors `tvlight`, Ice slide `tvice`, Patterns `tvpattern`, Who lives where `tvwho` |
| ♟ Board games | 4 | Gomoku `tvgomoku`, Ludo `tvludo`, Reversi `tvreversi`, Chinese chess `tvxiangqi` |
| 🏡 Simulation | 5 | My pet `tvpet`, Happy farm `tvfarm`, Little café `tvcafe`, Cake shop `tvbakery`, Dream aquarium `tvaquarium` |
| 📚 Learning | 27 | Mental math `tvmath`, Counting `tvcount`, Telling time `tvclock`, Chinese characters `tvhanzi`, Alphabet park `tvabc`, Shapes & colors `tvshapes`, Spot the difference `tvdiff`, Jigsaw `tvjigsaw`, Pinyin `tvpinyin`, Stroke order `tvstroke`, Poem fill-in `tvpoem`, Times tables `tvtimes`, Make ten `tvten`, Word park `tvword`, Animal friends `tvanimal`, Vehicles `tvvehicle`, Seasons & weather `tvseason`, My body `tvbody`, Coins `tvcoin`, Calendar `tvcalendar`, Safety guard `tvsafe`, Music notes `tvnote`, Flags `tvflag`, Solar system `tvspace`, Idioms `tvidiom`, Compare `tvcompare`, Measure words & opposites `tvmeasure` |
| 🎵 Music & creativity | 5 | Bear dress-up `tvdressup`, My room `tvroom`, Little piano `tvpiano`, Drum kit `tvdrum`, Fireworks `tvfirework` |

Recommended and grades: in Parent settings, pick a grade (全部年级 (all) / 小班 / 中班 / 大班 / 一年级 / 二年级 / 三年级+). ⭐ Recommended then shows only the games that suit that grade, with no repeats; the categories always show every game. Parent settings also holds baby mode (easier games), the break reminder and Art style: 手绘插画 (hand-painted, the default) or 简笔卡通 (the original simple cartoon). Games with painted art (so far 安全小卫士 `tvsafe`, 四季天气 `tvseason` including its dress-up clothes, 动物朋友 `tvanimal` including the hide-and-seek bush and tree, and 交通工具 `tvvehicle` for its vehicles, scenes, the little driver, the girl, the tow truck and the "who can help" situation pictures, plus the 14 kinds of fish and all 12 plants and decorations in 梦幻水族箱 `tvaquarium`, along with its shop buttons) switch both their cover and in-game pictures; the others keep their cartoon look either way. In the hand-painted style the emoji used across the games and the box menu (370 of them: icons, buttons, fruit, animals, faces) are painted pictures too. They live once in `common/emo/`, ship only in the bundle, and every text draw goes through `Emo.text`; the cartoon style, or a standalone game APK, shows the system emoji instead. The shared kids (`Toon`) and animal friends (`Critter`) that appear across the games are painted too: each of the 106 looks has five painted poses (standing, cheering, sad, side view, sleepy) in `common/chr/`, loaded by `ChrArt`. Painted characters keep the code-drawn size and position and animate as a whole (bob, squash, tilt, turn); a character holding something, and the cartoon style, still use the code drawing. Painted art lives in each game's `assets/<game>/art/`, the old cover is kept as `banner_classic.jpg`, and the game falls back to its code-drawn pictures when the style is cartoon or an image is missing. Back returns from the grid to the menu, and Back on the menu leaves the box. The grade ranges are in `docs/grade-filter-design.md`; the layout is described in `docs/hub-redesign/design.md`.

Font: in the bundle, the box and every game use LXGW WenKai (SIL OFL 1.1), subset to the characters the games use plus common characters, about 2 MB, kept in `common/font/`. Missing characters fall back to the system font, and standalone game APKs use the system font. See `common/font/README.md`.

My favorites: in any game grid, hold OK for about half a second (or press the remote's Menu key) to add or remove the selected game. Favorited cards get a small red heart, and ❤️ My favorites appears under Recommended, newest first. A short OK press still opens the game; in the grid it now opens on release. Removing the last favorite hides the menu item again. Design: `docs/favorites/design.md`.

## Controls

- Arrow keys move. OK confirms or does the main action.
- Back opens the pause menu during a game. Press it again in the menu to quit.
- In the menu, ▲ toggles music and ▼ toggles sound effects.
- On a gamepad, the D-pad and left stick act as arrow keys, A is OK, and B or Start is Back.
- High scores, level progress and drawings are saved on the device.

## Build

No Gradle. Each game's `build.sh` calls the Android SDK tools directly: aapt2, javac, d8, zipalign and apksigner.

You need:

- The Android SDK at `~/Library/Android/sdk`
- `build-tools/36.0.0` and `platforms/android-34`
- JDK 17 or newer
- The local debug keystore `~/.android/debug.keystore` (password `android`) for signing

```bash
sh tvdino/build.sh      # build one game, output tvdino/tvdino.apk
sh build-all.sh         # build all games
```

## Install on the TV

**Prebuilt APK.** Every push to `main` builds the bundle in GitHub Actions (`.github/workflows/release.yml`) and publishes it on the [Releases](https://github.com/jackPanyj/game-box/releases) page. Download `game-box.apk` from the latest release. It is signed with the same debug key as local builds (repository secret `DEBUG_KEYSTORE_B64`), so it installs over an existing copy and keeps save data.

**Updates inside the box.** The bundle's version code is the commit count on `main` (`git rev-list --count HEAD`), and each release tag ends with it (`build-<date>-<count>`). When the box opens, it checks the latest release in the background (at most every 6 hours) and downloads a newer `game-box.apk` to its cache. A red dot then appears next to ⚙️ Parent settings. Under Software update, press OK to open the system installer. The first time, Android asks you to allow 小游戏 to install apps. Errors stay silent; the row just says the check failed. The box only gets this once a build with the updater is installed, so that first install still goes through `adb`. Design: [docs/update-prompt/design.md](docs/update-prompt/design.md).

Turn on ADB debugging on the TV and connect to it:

```bash
adb connect <TV-IP>:5555
```

**Recommended: one APK with everything.** `build-bundle.sh` packs the game box and all games into a single APK (about 27 MB, still package `com.jack.tvgames`). Install it once and every game works from the box:

```bash
sh build-bundle.sh                                   # → bundle/game-box.apk
adb -s <TV-IP>:5555 install -r bundle/game-box.apk
```

Each game keeps its own save data inside the bundle (preference files are prefixed with the game name). A game's `assets/` folder (only `assets/tv<id>/` is allowed) is packed into the bundle as-is, so the same paths work in the bundle and in the single-game APK. Save data from separately installed games is not carried over.

**Alternative: one APK per game.** Build with `build-all.sh`, then install them all:

```bash
sh install-all.sh <TV-IP>:5555
```

If both are installed, the box opens the games inside the bundle.

**Keep ADB on (optional).** Some TVs (Xiaomi, for one) switch ADB debugging off about half a minute after a reboot. Grant the box one permission and opening the box turns ADB back on (it also re-checks a few times during the first 15 minutes after boot). It also listens for the boot broadcast, but Xiaomi force-stops the box on shutdown, so that broadcast never arrives there and ADB stays off until someone opens the box.

```bash
adb -s <TV-IP>:5555 shell pm grant com.jack.tvgames android.permission.WRITE_SECURE_SETTINGS
```

The grant survives `install -r` updates. Note that with ADB always on, any device on the same Wi-Fi can control the TV.

Minimum Android 5.0 (minSdk 21), target Android 9 (targetSdk 28). Runs on 32-bit TVs too.

## Layout

One directory per game:

- `AndroidManifest.xml`
- `build.sh`
- `res/`: banner, icon (vector drawable) and name
- `src/`:
  - `XxxActivity.java`: the game itself
  - `Sfx.java`: synthesized sound effects
  - `Music.java`: synthesized background music

Pixel-art patterns are defined in `archive/tvpixel/templates.py` (that game is archived). Running the script validates the patterns and generates `Templates.java`.
