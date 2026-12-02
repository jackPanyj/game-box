#!/bin/sh
# 一批游戏上线：编译 → 装到电视（跳过正在前台运行的）→ git 提交并推送
# 用法：MSG="提交说明" sh common/ship.sh tvaaa tvbbb ...
cd "$(dirname "$0")/.."
DEV=${DEV:-192.168.2.5:5555}
A() { ~/Library/Android/sdk/platform-tools/adb -s "$DEV" "$@"; }
FG=$(A shell dumpsys activity activities | grep -m1 mResumedActivity)
ok=0
for d in "$@"; do
  sh $d/build.sh >/dev/null 2>&1 || { echo "$d 编译失败"; continue; }
  if echo "$FG" | grep -q "com.jack.$d/"; then echo "$d 正在前台运行，没装"; continue; fi
  r=$(A install -r $d/$d.apk 2>&1 | tail -1)
  if [ "$r" = "Success" ]; then ok=$((ok+1)); else echo "$d 安装失败: $r"; fi
done
echo "装好 $ok 个"
rm -rf tv*/out
for d in "$@"; do git add "$d"; done
git add common docs build-all.sh install-all.sh README.md 2>/dev/null
git commit -q -m "$MSG

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>" && git push -q && git log --oneline | head -1
