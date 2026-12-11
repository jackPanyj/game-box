#!/bin/sh
# SVG 海报封面 → 游戏封面 jpg。用 Chrome 无头模式渲染（滤镜、纹理都能完整画出来），再缩成 640×360。
#   sh covergen/svg/render.sh            # 渲染这个目录里所有 <游戏目录名>.svg
#   sh covergen/svg/render.sh tvice      # 只渲染这几个
# 输出：tv<id>/res/drawable-nodpi/banner.jpg（盒子默认的插画风格封面）。
# 代码画的简笔封面（covergen 生成的那张）放在 banner_classic.jpg，家长设置选「简笔卡通」时盒子用它。
set -e
cd "$(dirname "$0")"
ROOT=$(cd ../.. && pwd)
CHROME="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
FFMPEG=${FFMPEG:-$(command -v ffmpeg || echo "$HOME/.local/bin/ffmpeg")}
TMP=$(mktemp -d)
[ $# -eq 0 ] && set -- $(ls *.svg | sed 's/\.svg$//')
for id in "$@"; do
  [ -f "$id.svg" ] || { echo "没有 $id.svg"; exit 1; }
  [ -d "$ROOT/$id" ] || { echo "没有游戏目录 $id"; exit 1; }
  "$CHROME" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
    --window-size=1280,720 --screenshot="$TMP/$id.png" "file://$PWD/$id.svg" >/dev/null 2>&1
  [ -s "$TMP/$id.png" ] || { echo "$id 渲染失败"; exit 1; }
  mkdir -p "$ROOT/$id/res/drawable-nodpi"
  "$FFMPEG" -y -loglevel error -i "$TMP/$id.png" -vf scale=640:360:flags=lanczos -q:v 3 "$ROOT/$id/res/drawable-nodpi/banner.jpg"
  echo "$id → $id/res/drawable-nodpi/banner.jpg"
done
rm -rf "$TMP"
