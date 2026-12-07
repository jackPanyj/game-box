#!/bin/sh
# 不用 Gradle，直接用 Android SDK 工具编译出 tvgames.apk
set -e
cd "$(dirname "$0")"
SDK="$HOME/Library/Android/sdk"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-34/android.jar"
rm -rf out && mkdir -p out/gen out/classes out/dex

"$BT/aapt2" compile --dir res -o out/res.zip
# 版本号和合集版一样用提交数（见 build-bundle.sh），不然装过合集版的电视上会被当成降级
VERSION_CODE=${VERSION_CODE:-$(git rev-list --count HEAD 2>/dev/null || echo 0)}
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml \
  --version-code "$VERSION_CODE" --version-name "$VERSION_CODE" --replace-version \
  --min-sdk-version 21 --target-sdk-version 28 \
  --java out/gen -o out/base.apk out/res.zip

javac --release 8 -nowarn -cp "$JAR" -d out/classes \
  $(find src out/gen -name '*.java')
"$BT/d8" --min-api 21 --lib "$JAR" --output out/dex $(find out/classes -name '*.class')

cp out/base.apk out/unsigned.apk
(cd out/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 out/unsigned.apk out/aligned.apk
# 用本机的 Android 调试证书签名（默认口令 android）
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android \
  --out tvgames.apk out/aligned.apk
"$BT/apksigner" verify tvgames.apk && ls -l tvgames.apk
