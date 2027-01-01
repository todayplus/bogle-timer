#!/usr/bin/env bash
# Gradle 없이 안드로이드 SDK 도구만으로 APK를 만든다. 사용: android/build.sh <버전번호>
set -euo pipefail
cd "$(dirname "$0")"
V=${1:-1}; SDK=${ANDROID_HOME:?ANDROID_HOME 필요}
BT=$SDK/build-tools/$(ls "$SDK/build-tools" | grep -E '^[0-9.]+$' | sort -V | tail -1)
JAR=$SDK/platforms/$(ls "$SDK/platforms" | grep -E '^android-(3[4-9]|[4-9][0-9])(\.[0-9]+)?$' | sort -V | head -1)/android.jar
echo "도구: $BT"; echo "플랫폼: $JAR"
rm -rf build; mkdir -p build/{assets,gen,classes,dex}
cp ../index.html ../manifest.webmanifest ../icon-192.png ../icon-512.png build/assets/
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A build/assets --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 --version-code "$V" --version-name "2.$V" --auto-add-overlay build/res.zip
javac --release 11 -encoding UTF-8 -cp "$JAR" -d build/classes $(find java build/gen -name '*.java')
"$BT/d8" --release --min-api 26 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
"$BT/apksigner" sign --ks "${KEYSTORE:?}" --ks-pass "pass:${KEYSTORE_PASS:?}" --out build/bogle-timer.apk build/aligned.apk
"$BT/apksigner" verify --print-certs build/bogle-timer.apk
"$BT/aapt2" dump badging build/bogle-timer.apk | head -3
