#!/bin/sh
# 编译所有游戏（每个 tv* 目录里的 build.sh）
set -e
cd "$(dirname "$0")"
for d in tv*/; do
  d=${d%/}
  [ -f "$d/build.sh" ] || continue
  printf '%-12s ' "$d"
  sh "$d/build.sh" > "/tmp/build-$d.log" 2>&1 && tail -1 "/tmp/build-$d.log" || { echo "失败，见 /tmp/build-$d.log"; exit 1; }
done
