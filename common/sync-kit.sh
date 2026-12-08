#!/bin/sh
# 共享角色库 + 界面库（Toon / Critter / Ui）复制到游戏里。
#   sh common/sync-kit.sh tvdino tvhop   # 给这几个游戏加上（或更新）
#   sh common/sync-kit.sh                # 更新所有已经用了角色库的游戏
cd "$(dirname "$0")/.."
if [ $# -eq 0 ]; then
  set -- $(for f in tv*/src/com/jack/*/Toon.java kitdemo/src/com/jack/*/Toon.java; do [ -f "$f" ] && echo "$f" | cut -d/ -f1; done)
fi
for d in "$@"; do
  d=${d%/}
  pkg="com.jack.$d"
  dir="$d/src/com/jack/$d"
  [ -d "$dir" ] || { echo "跳过 $d（没有 $dir）"; continue; }
  for k in Toon Critter Ui Emo ChrArt; do   # Ui 写字用 Emo.text（手绘 emoji）
    sed "s/__PKG__/$pkg/" "common/$k.java.tmpl" > "$dir/$k.java"
  done
  echo "已同步 $d"
done
