# 航拍屏保转接（aerialsaver）

小米电视（MiTV-MFTP0，安卓 9）把安卓原生屏保（DreamService）删了，Aerial Views 设不成系统屏保。
这个小工具接管小米的闲置屏保：系统闲置 2 分钟时 `MitvPowerManagerService` 会发隐式广播
`com.duokan.intent.action.show.screensaver`，我们收到后等 1.2 秒，让小米屏保退出，再打开
Aerial Views 的 `TestActivity`（航拍播放界面，按任意键退出）。正在放视频或音乐时不弹。

- 依赖：先装 [Aerial Views](https://github.com/theothernt/AerialViews)（`com.neilturner.aerialviews`）。
- 编译：`sh build.sh` → `aerialsaver.apk`（targetSdk 25，manifest 里的接收器才收得到隐式广播）。
- 安装后要先「激活」一次，否则安卓不给从没打开过的应用发广播。打开桌面上的「航拍屏保」图标（会预览一次），或者：
  `adb shell am broadcast -f 0x20 -a com.jack.aerialsaver.PING -n com.jack.aerialsaver/.SaverReceiver`
- 查日志：`adb logcat -s AerialSaver`
- 不想用了：卸载 `com.jack.aerialsaver`，就恢复成小米自带屏保。
