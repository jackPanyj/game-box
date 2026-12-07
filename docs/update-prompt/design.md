# 盒子内更新提示：设计

## 为什么做

现在每次推送到 main，GitHub Actions 都会在 Releases 发一个新的 `game-box.apk`。但电视上只能用 Mac 执行 `adb install -r` 来装，电视要开着，Mac 也要在旁边。目标是让盒子自己发现新版本并下载好，家长按几下遥控器就能装上。

## 目标

- 打开盒子时在后台检查 GitHub 最新 Release。有新版本就在后台下载 APK，下完给出提示。
- 家长在「家长设置」里按 OK，打开系统安装界面，确认后覆盖安装，存档保留（签名不变）。
- 完全不打断小孩：不弹窗，焦点不跳，玩游戏时什么都不显示。

## 不做

- 静默安装：要系统权限，拿不到。
- 通过电视自己的 adb 给自己装：要处理 adb 密钥授权，太绕。
- 改电视设置：「允许小游戏安装应用」第一次由家长自己在系统弹出的引导里打开。
- 单个游戏的 APK 不做更新，只有合集版（com.jack.tvgames）做。
- 后台定时检查、开机检查都不做。只在打开盒子时检查。

## 不能出现的情况

- 网络不通或下载失败时出现报错、卡顿或弹窗。失败一律不显示，下次打开盒子再试。
- 半截下载的文件被当成完整的拿去安装。
- 本地版本被提示「升级」到同一个版本。

## 方案取舍

1. **盒子直接从 GitHub 下载（采用）。** 仓库是公开的，`api.github.com/repos/jackPanyj/game-box/releases/latest` 和 Release 附件都能匿名访问。电视上有 Clash，GitHub 应该能打开；还没在电视上实测，是验收项。
2. 安装包镜像到 osaka 的 nginx：要多维护一份文件，还得给 CI 配 SSH 密钥。只有电视实测打不开 GitHub 时才退回到这个方案。
3. 由 Mac 定时用 adb 推送：用户选了在盒子里提示，不做。

## 怎么做（已定）

- **版本号**
  - 用 main 上的提交数（`git rev-list --count HEAD`）。`build-bundle.sh` 自己算，然后用 aapt2 的 `--version-code`、`--version-name` 和 `--replace-version` 写进清单。也可以用环境变量 `VERSION_CODE` 指定。
  - CI 用完整历史（`fetch-depth: 0`），tag 改成 `build-日期-提交数`。
  - 盒子取 tag 最后一段的数字，和自己的 `versionCode` 比，大才算新版本。
  - 实现时改过一次：原来打算本地用 0、CI 用构建序号。但模拟器实测，本地包的 0 装不上已有的 1（`INSTALL_FAILED_VERSION_DOWNGRADE`），以后 `adb install -r` 也会一直失败。用提交数，本地和 CI 打同一个提交得到的版本号相同，就没这个问题了。
- **检查**
  - `HubActivity.onCreate` 时启动后台线程。距上次检查不到 6 小时就跳过，时间记在 prefs 里。
  - 用 `HttpURLConnection` 读 latest release 的 JSON，取 `tag_name` 和名为 `game-box.apk` 的附件下载地址。
  - 连接超时 10 秒，读取超时 20 秒。
- **下载**
  - 先存成 `getExternalCacheDir()/update.apk.part`，下完、长度和 JSON 里的 `size` 对上后，再改名为 `update-<序号>.apk`。之前的旧文件一并删掉。
  - 已经有同一序号的完整文件就不重复下载。
- **提示**
  - 下载好后，左侧菜单「⚙️ 家长设置」的右边出现一个小红点。
  - 家长设置里加第 4 行「软件更新」，右侧显示状态：
    - 当前版本 N · 已是最新
    - 有新版本 M · 按 OK 安装
    - 检查失败（不显示具体原因）
  - 选中这一行按 OK：有新版就安装，没有就立即重新检查一次（忽略 6 小时间隔）。
- **安装**
  - 清单加 `REQUEST_INSTALL_PACKAGES` 权限，再加一个自己写的最小 `ContentProvider`，只把这个 APK 文件以 `content://` 地址提供出去。不引入 support 库。
  - 用 `ACTION_VIEW` 加 `application/vnd.android.package-archive` 打开系统安装界面。
  - 如果 `canRequestPackageInstalls()` 返回 false，先打开系统的「安装未知应用」页面，让家长打开开关（只在 API 26 及以上）。
- **改动范围**
  - 新文件 `tvgames/src/com/jack/tvgames/Updater.java`，负责检查、下载和发起安装，和界面无关。
  - HubActivity 只改三处：读状态显示、画小红点、在家长设置里加一行。

## 和之前口头方案的不同

当初说的是「盒子顶部一张小卡片，按 OK 安装」。改成放在家长设置里，是因为游戏网格里 OK 已经用来开游戏：顶部卡片要单独抢焦点，小孩也容易误按。现在入口在家长设置里，左侧菜单的小红点负责提醒。

## 留给实现者

- 小红点和第 4 行的具体样式，跟现有 iOS 风格列表保持一致。
- JSON 解析用 `org.json`（系统自带）。
- README 两份同步写上更新方式，以及第一次需要允许安装。
