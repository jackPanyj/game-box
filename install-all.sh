#!/bin/sh
# 把编译好的所有游戏装到电视：sh install-all.sh <电视IP:5555>
# 会跳过电视上正在前台运行的那个游戏，免得把正在玩的人踢出去。
cd "$(dirname "$0")"
DEV="${1:?用法：sh install-all.sh <电视IP:5555>}"
FG=$(adb -s "$DEV" shell dumpsys activity activities | grep -m1 mResumedActivity)
for apk in tv*/tv*.apk; do
  pkg="com.jack.$(basename "$apk" .apk)"
  if echo "$FG" | grep -q "$pkg/"; then echo "$pkg 正在前台运行，跳过"; continue; fi
  printf '%-22s ' "$pkg"; adb -s "$DEV" install -r "$apk" | tail -1
done
