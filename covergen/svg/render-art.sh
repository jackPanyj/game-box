#!/bin/sh
# 游戏内插画素材：covergen/svg/<游戏目录名>-art/*.svg → <游戏目录名>/assets/<游戏目录名>/art/
#   sh covergen/svg/render-art.sh tvice
# 每个 svg 按它自己的 width/height 渲染（Chrome 无头模式，透明底）。
# 文件名以 bg 开头的输出 jpg（整屏背景，不透明），其余输出带透明通道的 webp。
#
# 分层（给代码做动画用）：svg 根节点下带 data-layer="名字" 的 <g>，会另外各导出一张 <文件名>_<名字>.webp，
# 再导出一张去掉所有分层的 <文件名>_base.webp；每层都是整张画布大小，叠回去位置天然对齐。
# 分层的 data-pivot="x,y"（转轴，画布像素）和 data-z（back / front）写进 art/layers.txt，
# 每行：文件名 层名 x y z。
set -e
cd "$(dirname "$0")"
id=${1:?用法: render-art.sh tv<id>}
SRC="$PWD/$id-art"
ROOT=$(cd ../.. && pwd)
OUT="$ROOT/$id/assets/$id/art"
CHROME="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
FFMPEG=${FFMPEG:-$(command -v ffmpeg || echo "$HOME/.local/bin/ffmpeg")}
[ -d "$SRC" ] || { echo "没有 $SRC"; exit 1; }
mkdir -p "$OUT"
TMP=$(mktemp -d)
: > "$TMP/layers.txt"

# shot <svg> <w> <h> <输出名>：渲染一张，按名字转成 jpg / webp
shot() {
  "$CHROME" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
    --default-background-color=00000000 --window-size="$2,$3" --screenshot="$TMP/$4.png" "file://$1" >/dev/null 2>&1
  [ -s "$TMP/$4.png" ] || { echo "$4 渲染失败"; exit 1; }
  case "$4" in
    bg*) "$FFMPEG" -y -loglevel error -i "$TMP/$4.png" -q:v 3 "$OUT/$4.jpg"; echo "$4.jpg ${2}x$3" ;;
    *)   "$FFMPEG" -y -loglevel error -i "$TMP/$4.png" -c:v libwebp -lossless 0 -q:v 88 -pix_fmt yuva420p "$OUT/$4.webp"; echo "$4.webp ${2}x$3" ;;
  esac
}

# 往 svg 开头标签后面插一段 <style>，另存一份
inject() {
  python3 - "$1" "$2" "$3" <<'EOF'
import re, sys
src, css, dst = sys.argv[1:]
s = open(src, encoding='utf-8').read()
m = re.search(r'<svg\b[^>]*>', s)
open(dst, 'w', encoding='utf-8').write(s[:m.end()] + '<style>' + css + '</style>' + s[m.end():])
EOF
}

for f in "$SRC"/*.svg; do
  n=$(basename "$f" .svg)
  w=$(sed -n 's/.*<svg[^>]* width="\([0-9]*\)".*/\1/p' "$f" | head -1)
  h=$(sed -n 's/.*<svg[^>]* height="\([0-9]*\)".*/\1/p' "$f" | head -1)
  [ -n "$w" ] && [ -n "$h" ] || { echo "$n.svg 缺 width/height"; exit 1; }
  shot "$f" "$w" "$h" "$n"
  layers=$(python3 - "$f" "$n" "$TMP/layers.txt" <<'EOF'
import re, sys
f, n, out = sys.argv[1:]
s = open(f, encoding='utf-8').read()
names = []
with open(out, 'a') as o:
    for m in re.finditer(r'<g\b[^>]*\bdata-layer="([a-z0-9]+)"[^>]*>', s):
        tag, name = m.group(0), m.group(1)
        pv = re.search(r'data-pivot="\s*([-0-9.]+)\s*,\s*([-0-9.]+)\s*"', tag)
        z = re.search(r'data-z="(back|front)"', tag)
        o.write('%s %s %s %s %s\n' % (n, name, pv.group(1) if pv else 0, pv.group(2) if pv else 0, z.group(1) if z else 'mid'))
        names.append(name)
print(' '.join(names))
EOF
)
  [ -n "$layers" ] || continue
  inject "$f" '[data-layer]{display:none !important}' "$TMP/$n-base.svg"
  shot "$TMP/$n-base.svg" "$w" "$h" "${n}_base"
  for L in $layers; do
    inject "$f" "svg > :not(defs):not(style):not([data-layer=\"$L\"]){display:none !important}[data-layer=\"$L\"]{display:inline !important}" "$TMP/$n-$L.svg"
    shot "$TMP/$n-$L.svg" "$w" "$h" "${n}_$L"
  done
done
if [ -s "$TMP/layers.txt" ]; then cp "$TMP/layers.txt" "$OUT/layers.txt"; else rm -f "$OUT/layers.txt"; fi
rm -rf "$TMP"
