#!/bin/sh
# 冒烟测试：sh common/smoke.sh tvhop HopActivity "23 23 22 22" ...
# 每个游戏：编译、装到模拟器、开局、按几下键、截图到 $SHOT 目录、检查有没有崩溃
cd "$(dirname "$0")/.."
SHOT=${SHOT:-/tmp}
E() { ~/Library/Android/sdk/platform-tools/adb -s emulator-5554 "$@"; }
while [ $# -ge 3 ]; do
  d=$1; act=$2; keys=$3; shift 3
  sh $d/build.sh >/dev/null 2>&1 || { echo "$d 编译失败"; continue; }
  E logcat -c; E install -r $d/$d.apk >/dev/null
  E shell am start -n com.jack.$d/.$act >/dev/null; sleep 2
  E shell input keyevent 23; sleep 1.2
  for k in $keys; do E shell input keyevent $k; sleep 0.3; done
  sleep 1; E exec-out screencap -p > $SHOT/smoke_$d.png; sips -Z 640 $SHOT/smoke_$d.png >/dev/null
  echo "$d 崩溃次数: $(E logcat -d -s AndroidRuntime:E | grep -c FATAL)"
  E shell am force-stop com.jack.$d
done
