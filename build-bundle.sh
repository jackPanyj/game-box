#!/bin/sh
# 合集版：把游戏盒子和所有游戏打成一个 APK（包名仍是 com.jack.tvgames，桌面上只有一个「小游戏」）。
# 用法：sh build-bundle.sh   → bundle/game-box.apk
#
# 做法：
# - 资源只用游戏盒子自己的，再把每个游戏的封面放进来，叫 banner_<游戏目录名>.jpg；盒子发现这个封面就直接打开包里的游戏。
# - 所有游戏的 Java 源码一起编译（每个游戏有自己的包名，不会冲突）。游戏代码不引用 R，所以不需要它们各自的资源。
# - 各游戏的存档文件名前面加上游戏名（getSharedPreferences("x") → "tvhop_x"），免得在同一个 APK 里互相覆盖。
# - 游戏的 assets/（只允许 assets/tv<id>/ 一个文件夹）原样放进 APK 的 assets/；ogg 不压缩，SoundPool 才能 openFd。
# - Manifest 里给每个游戏登记一个 Activity（不对外开放，只从盒子进）。
# - 版本号 = main 上的提交数（git rev-list --count HEAD），本地和 CI 同一个提交算出来一样：
#   盒子拿它和 Release tag 末尾的数字比，判断有没有新版；本地装过的包也不会被 CI 的包当成「降级」。
set -e
cd "$(dirname "$0")"
SDK="$HOME/Library/Android/sdk"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-34/android.jar"
B=bundle/out
VERSION_CODE=${VERSION_CODE:-$(git rev-list --count HEAD 2>/dev/null || echo 0)}
rm -rf "$B" && mkdir -p "$B/res" "$B/src" "$B/gen" "$B/classes" "$B/dex" "$B/assets"

# 资源：盒子的 res + 每个游戏的封面
cp -R tvgames/res/. "$B/res/"
mkdir -p "$B/res/drawable-nodpi"
ACTS=""
for d in tv*/; do
  d=${d%/}
  [ "$d" = tvgames ] && continue
  [ -f "$d/res/drawable-nodpi/banner.jpg" ] || { echo "跳过 $d（没有封面）"; continue; }
  cp "$d/res/drawable-nodpi/banner.jpg" "$B/res/drawable-nodpi/banner_$d.jpg"
  # 有手绘封面的游戏另带一张简笔版封面（家长设置里画面风格选“简笔卡通”时用）
  [ -f "$d/res/drawable-nodpi/banner_classic.jpg" ] && cp "$d/res/drawable-nodpi/banner_classic.jpg" "$B/res/drawable-nodpi/bannerc_$d.jpg"
  # 源码复制一份，存档名加前缀
  mkdir -p "$B/src/$d"
  cp -R "$d/src/." "$B/src/$d/"
  find "$B/src/$d" -name '*.java' -exec sed -i '' "s/getSharedPreferences(/getSharedPreferences(\"${d}_\" + /g" {} +
  # 资源文件：tv<id>/assets/ 下只能有一个文件夹 tv<id>/，合集和单装用同一个路径读
  if [ -d "$d/assets" ]; then
    for f in "$d/assets"/* "$d/assets"/.[!.]*; do
      [ -e "$f" ] || continue
      case "$f" in */.DS_Store) continue;; esac
      [ "$f" = "$d/assets/$d" ] || { echo "错误：$f 不合规，$d/assets/ 下只能有 $d/ 一个文件夹" >&2; exit 1; }
    done
    [ -d "$d/assets/$d" ] && cp -R "$d/assets/." "$B/assets/"
  fi
  act=$(grep -o 'android:name="\.[A-Za-z0-9]*Activity"' "$d/AndroidManifest.xml" | head -1 | sed 's/android:name="\.\(.*\)"/\1/')
  ACTS="$ACTS
        <activity android:name=\"com.jack.$d.$act\" android:exported=\"false\" android:screenOrientation=\"landscape\" android:theme=\"@android:style/Theme.NoTitleBar.Fullscreen\" />"
done
mkdir -p "$B/src/tvgames" && cp -R tvgames/src/. "$B/src/tvgames/"
# 字体：霞鹜文楷（只留游戏里用到的字 + GB2312 一级常用字，见 common/font/README.md），盒子和游戏都从 assets/font/ 读
mkdir -p "$B/assets/font" && cp common/font/wenkai.ttf "$B/assets/font/"
# 手绘 emoji：所有游戏和盒子共用一套（assets/emo/<码位>.webp，见 common/emo/ 和 common/Emo.java.tmpl）
[ -d common/emo ] && mkdir -p "$B/assets/emo" && cp common/emo/*.webp "$B/assets/emo/"
# 手绘角色：Toon / Critter 每种外观 5 张（assets/chr/，见 common/chr/ 和 common/ChrArt.java.tmpl）
[ -f common/chr/index.txt ] && mkdir -p "$B/assets/chr" && cp common/chr/index.txt common/chr/*.webp "$B/assets/chr/"

# Manifest：盒子的 Manifest，在 </application> 前插入所有游戏的 Activity
python3 - "$B/AndroidManifest.xml" "$ACTS" <<'PY'
import sys
out, acts = sys.argv[1], sys.argv[2]
m = open('tvgames/AndroidManifest.xml', encoding='utf-8').read()
m = m.replace('</application>', acts + '\n    </application>', 1)
open(out, 'w', encoding='utf-8').write(m)
PY

"$BT/aapt2" compile --dir "$B/res" -o "$B/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest "$B/AndroidManifest.xml" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_CODE" --replace-version \
  --min-sdk-version 21 --target-sdk-version 28 \
  -A "$B/assets" -0 ogg \
  --java "$B/gen" -o "$B/base.apk" "$B/res.zip"

javac --release 8 -nowarn -encoding UTF-8 -cp "$JAR" -d "$B/classes" $(find "$B/src" "$B/gen" -name '*.java')
"$BT/d8" --min-api 21 --lib "$JAR" --output "$B/dex" $(find "$B/classes" -name '*.class')

cp "$B/base.apk" "$B/unsigned.apk"
(cd "$B/dex" && zip -q ../unsigned.apk classes*.dex)
"$BT/zipalign" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android \
  --out bundle/game-box.apk "$B/aligned.apk"
"$BT/apksigner" verify bundle/game-box.apk
rm -rf "$B"
ls -l bundle/game-box.apk
