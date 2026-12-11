#!/bin/sh
# 不用 Gradle，直接用 Android SDK 工具编译出 tvcross.apk
set -e
cd "$(dirname "$0")"
SDK="$HOME/Library/Android/sdk"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-34/android.jar"
rm -rf out && mkdir -p out/gen out/classes out/dex

"$BT/aapt2" compile --dir res -o out/res.zip
# assets/tvcross/art/ 里是插画素材（covergen/svg/tvcross-art/ 导出）；没有 assets 目录时跳过
ASSET_ARGS=""
[ -d assets ] && ASSET_ARGS="-A assets"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml \
  --min-sdk-version 21 --target-sdk-version 28 $ASSET_ARGS \
  --java out/gen -o out/base.apk out/res.zip

javac --release 8 -nowarn -cp "$JAR" -d out/classes \
  $(find src out/gen -name '*.java')
"$BT/d8" --min-api 21 --lib "$JAR" --output out/dex $(find out/classes -name '*.class')

cp out/base.apk out/unsigned.apk
(cd out/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 out/unsigned.apk out/aligned.apk
# 用本机的 Android 调试证书签名（默认口令 android）
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android \
  --out tvcross.apk out/aligned.apk
"$BT/apksigner" verify tvcross.apk && ls -l tvcross.apk
