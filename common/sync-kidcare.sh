#!/bin/sh
# 把 KidCare（和配套的 Tune、Emo）模板复制到每个游戏（游戏盒子 tvgames 除外，它的 Emo 单独生成）
cd "$(dirname "$0")/.."
for d in tv*/; do
  d=${d%/}
  [ "$d" = tvgames ] && continue
  pkg="com.jack.$d"
  dir="$d/src/com/jack/$d"
  [ -d "$dir" ] || continue
  sed "s/__PKG__/$pkg/" common/KidCare.java.tmpl > "$dir/KidCare.java"
  sed "s/__PKG__/$pkg/" common/Tune.java.tmpl > "$dir/Tune.java"
  sed "s/__PKG__/$pkg/" common/Emo.java.tmpl > "$dir/Emo.java"
  sed "s/__PKG__/$pkg/" common/ChrArt.java.tmpl > "$dir/ChrArt.java"
done
# 手机手柄和 KidCare 配套（KidCare 里会调用它）
sh common/sync-phonepad.sh
