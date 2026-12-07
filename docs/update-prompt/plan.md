# 盒子内更新提示：实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal：** 合集版盒子打开时，后台检查 GitHub 最新 Release 并下载新 APK；家长在「家长设置 → 软件更新」里按 OK 打开系统安装界面。

**Architecture：** 新建 `UpdateInfo`（纯 Java，负责解析和比较版本，可以在桌面上测试）和 `Updater`（Android 端，负责联网、下载、安装）。另加一个最小的 `ApkProvider`，通过 `content://` 地址把 APK 交给系统安装器。HubActivity 只读取 Updater 的状态：画小红点，在家长设置里加第 4 行。版本号在构建时用 aapt2 写入，CI 传入 `GITHUB_RUN_NUMBER`。

**Tech Stack：** Java 8，Android SDK 34，用 aapt2/javac/d8 直接编译，不用 Gradle，也不引入 support 库。

**Spec：** `docs/update-prompt/design.md`

## Global Constraints

- 只改合集版的盒子（com.jack.tvgames）。各游戏自己的 APK 不动。
- Release 接口地址：`https://api.github.com/repos/jackPanyj/game-box/releases/latest`。附件名是 `game-box.apk`。tag 格式是 `build-YYYYMMDD-<序号>`。
- 检查间隔为 6 小时，时间记在 prefs 的 `update_checked`（毫秒）。连接超时 10 秒，读取超时 20 秒。
- 下载先写到 `getExternalCacheDir()/update.apk.part`。下完后长度要等于 JSON 里的 `size`，才能改名为 `update-<序号>.apk`。改名时删掉其他 `update-*.apk`。
- 本地构建的 versionCode 默认是 0。CI 构建用 `GITHUB_RUN_NUMBER`。
- 任何失败都不弹窗、不报错，家长设置里只显示「检查失败」。
- commit 用英文。README.md 和 README.zh-CN.md 保持同步。

## Review Focus

- **JSON 里没有 `game-box.apk` 附件**（比如 CI 只发了一半）：应该当作没有新版本，不能崩溃。由 Task 1 的测试 `noApkAsset` 覆盖。
- **tag 不是 `build-…-数字` 格式**（比如手动建的 Release）：序号当作 -1，永远不算新版本。由 Task 1 的测试 `badTag` 覆盖。
- **下载中途断网、留下 .part 文件**：下次重新下载，不能安装这个半截文件。Task 2 只在长度核对通过后才改名，验收时用模拟器断网验证。
- **用户在下载过程中进入游戏或退出盒子**：后台线程不能操作已经销毁的 View。状态只写到 Updater 的静态字段里，HubView 绘制时去读。
- **电视上「安装未知应用」开关没开**：要先打开系统设置页面，不能直接调用安装接口然后失败。Task 2 用 `canRequestPackageInstalls()` 判断。

---

### Task 1：版本号写入和解析

**Files：**
- Modify：`build-bundle.sh`，在 aapt2 link 那一行加 `--version-code "${VERSION_CODE:-0}" --version-name "${VERSION_CODE:-0}" --replace-version`
- Modify：`.github/workflows/release.yml`，在 Build bundle 步骤的 `env:` 里加 `VERSION_CODE: ${{ github.run_number }}`
- Create：`tvgames/src/com/jack/tvgames/UpdateInfo.java`
- Create：`tvgames/test/UpdateInfoTest.java`、`tvgames/test/run.sh`，写法照 `tvenglish/test/run.sh`，只编译 `UpdateInfo.java` 和测试

**Interfaces（Produces）：**
- `final class UpdateInfo { final int build; final String apkUrl; final long size; }`
- `static UpdateInfo UpdateInfo.parse(String json)`：取 `tag_name` 的最后一段数字作为 build（取不到就是 -1），在 `assets` 里找 `"name":"game-box.apk"`，取它的 `browser_download_url` 和 `size`。找不到附件时 apkUrl 为 null。不依赖 org.json，用字符串查找实现，这样才能在桌面上测试。
- `static int UpdateInfo.buildOf(String tag)`
- `boolean isNewerThan(int versionCode)`：条件是 `build > versionCode && apkUrl != null && size > 0`。

- [ ] **Step 1：写测试**（`main` 里自己断言，失败时 `System.exit(1)`，和 tvenglish 的测试一样）
  - `normal`：一份真实格式的 JSON，tag 为 `build-20261207-42`，assets 里有 `notes.txt` 和 `game-box.apk`（size 8123456）。断言 build == 42、apkUrl 以 `/game-box.apk` 结尾、size == 8123456、`isNewerThan(41)` 为真、`isNewerThan(42)` 为假。
  - `noApkAsset`：assets 里只有 `other.zip`。断言 apkUrl == null，`isNewerThan(0)` 为假。
  - `badTag`：tag 为 `v1.0`。断言 build == -1，`isNewerThan(0)` 为假。
  - `localBuild`：`isNewerThan(0)` 在 build=1 时为真。
- [ ] **Step 2：** 运行 `sh tvgames/test/run.sh`，应该编译失败，报找不到 UpdateInfo。
- [ ] **Step 3：** 实现 `UpdateInfo`，并改 build-bundle.sh 和 release.yml。
- [ ] **Step 4：** 再跑一次 `sh tvgames/test/run.sh`，应该全部通过。再跑 `VERSION_CODE=7 sh build-bundle.sh && aapt2 dump badging bundle/game-box.apk | head -1`，输出里应该有 `versionCode='7'`。
- [ ] **Step 5：** 提交，信息为 `hub: version code from build number, release JSON parser`。

### Task 2：Updater 和 ApkProvider

**Files：**
- Create：`tvgames/src/com/jack/tvgames/Updater.java`
- Create：`tvgames/src/com/jack/tvgames/ApkProvider.java`
- Modify：`tvgames/AndroidManifest.xml`，加 `REQUEST_INSTALL_PACKAGES` 权限，再加 `<provider android:name=".ApkProvider" android:authorities="com.jack.tvgames.apk" android:exported="false" android:grantUriPermissions="true" />`

**Interfaces：**
- Consumes：Task 1 的 `UpdateInfo.parse` 和 `isNewerThan`。
- Produces：
  - `static final int Updater.IDLE=0, CHECKING=1, LATEST=2, READY=3, FAILED=4`
  - `static volatile int Updater.state`，`static volatile int Updater.newBuild`
  - `static int Updater.currentBuild(Context)`：返回 versionCode。
  - `static void Updater.check(Context ctx, boolean force)`：不是 force 且距上次检查不到 6 小时，就直接返回。如果已经在检查中，也直接返回。否则起一个后台线程，按「检查 → 下载 → 改名」走一遍，最后把状态设成 READY、LATEST 或 FAILED。启动时如果磁盘上已经有一个比当前版本新的完整 `update-N.apk`，直接设为 READY，不用再联网。
  - `static void Updater.install(Activity a)`：在 API 26 及以上且 `!canRequestPackageInstalls()` 时，打开 `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`（带上 `package:com.jack.tvgames`）。否则用 `ACTION_VIEW`，地址是 `content://com.jack.tvgames.apk/update.apk`，类型 `application/vnd.android.package-archive`，加 `FLAG_GRANT_READ_URI_PERMISSION | FLAG_ACTIVITY_NEW_TASK`。
- `ApkProvider`：只实现 `openFile`，返回当前 READY 的那个 APK 文件，只读。`getType` 返回上面的 MIME。其余方法返回 null 或 0。

- [ ] **Step 1：** 实现上面三项，然后跑 `sh build-bundle.sh`，应该编译通过。
- [ ] **Step 2（模拟器验证）：** 装到 tvgames_test 模拟器，版本号为 0。打开盒子后，`adb logcat -s Updater` 里应该能看到 `ready build=N`，`files/…/update-N.apk` 的大小等于 Release 上的附件大小。然后断网再强制检查，状态应该变成 FAILED，界面上没有任何弹窗。
- [ ] **Step 3：** 提交，信息为 `hub: background update check and download`。

### Task 3：界面和文档

**Files：**
- Modify：`tvgames/src/com/jack/tvgames/HubActivity.java`
  - `onCreate` 里调用 `Updater.check(this, false)`。
  - 左侧菜单「⚙️ 家长设置」那一项，在 `Updater.state == READY` 时，标题右边画一个直径约 10 的红点。
  - 家长设置加第 4 行：`setKey` 里把 `setSel < 2` 改成 `setSel < 3`，`setPop`、`setK` 两个数组的长度跟着改；`drawSettings` 里增加一行。
    - 标题：「软件更新」
    - 右侧文字随状态变化：READY 显示 `有新版本 <newBuild> · 按 OK 安装`；LATEST 显示 `当前版本 <currentBuild> · 已是最新`；CHECKING 显示 `正在检查…`；FAILED 显示 `检查失败 · 按 OK 重试`；IDLE 显示 `当前版本 <currentBuild>`。
  - 在这一行按 OK：READY 时调用 `Updater.install(activity)`，否则调用 `Updater.check(ctx, true)`。
  - 状态变化后要重绘：Updater 在主线程上 post 一个 Runnable，赋给 `Updater.onChange`，HubActivity 在 onResume 里设置，onPause 里清掉。PhonePad.onChange 就是这么做的。
- Modify：`README.md`、`README.zh-CN.md`，在 Prebuilt APK 那一段后面补充：盒子会自动检查更新；到家长设置 → 软件更新里安装；第一次要在系统弹出的页面里允许「小游戏」安装应用。
- Modify：`docs/GAME_GUIDE.md`，只有里面提到家长设置行数时才需要改。

- [ ] **Step 1：** 实现上面的改动，然后跑 `sh build-bundle.sh`，应该通过。
- [ ] **Step 2（模拟器验证）：** 先装一个 versionCode 为 0 的包。打开后，左侧家长设置旁边应该出现红点，第 4 行显示「有新版本 N · 按 OK 安装」。按 OK 后应该先出现「安装未知应用」设置页，打开开关返回，再按 OK 出现系统安装界面。装完再打开盒子，第 4 行显示「当前版本 N · 已是最新」，红点消失，原来的年级设置还在。截图留证。
- [ ] **Step 3：** 提交，信息为 `hub: update row in parent settings, README`。

### 验收（电视，要用户同意后再做）

- 电视上能否访问 `api.github.com` 和附件下载地址（经电视上的 Clash），这一项现在还没验证。如果访问不了，就退回设计文档里的 osaka 镜像方案，再找用户确认。
