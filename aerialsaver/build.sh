#!/bin/sh
# 航拍屏保转接：sh build.sh → aerialsaver.apk
set -e
cd "$(dirname "$0")"
SDK="$HOME/Library/Android/sdk"; BT="$SDK/build-tools/36.0.0"; JAR="$SDK/platforms/android-34/android.jar"
O=out; rm -rf $O && mkdir -p $O/classes $O/dex
# targetSdk 25：manifest 里登记的接收器才能收到系统的隐式广播（26 起被限制）
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml --min-sdk-version 21 --target-sdk-version 25 -o $O/base.apk
javac --release 8 -nowarn -encoding UTF-8 -cp "$JAR" -d $O/classes $(find src -name '*.java')
"$BT/d8" --min-api 21 --lib "$JAR" --output $O/dex $(find $O/classes -name '*.class')
cp $O/base.apk $O/unsigned.apk && (cd $O/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 $O/unsigned.apk $O/aligned.apk
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out aerialsaver.apk $O/aligned.apk
rm -rf $O aerialsaver.apk.idsig
ls -l aerialsaver.apk
