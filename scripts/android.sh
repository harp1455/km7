#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
BT=${BT:-${ANDROID_HOME:-}/build-tools/35.0.0}
JAR=${JAR:-${ANDROID_HOME:-}/platforms/android-36/android.jar}
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP"/{assets,classes,dex} dist
cp index.html "$TMP/assets/"
"$BT/aapt2" compile --dir android/res -o "$TMP/res.zip"
"$BT/aapt2" link -o "$TMP/raw.apk" -I "$JAR" --manifest android/AndroidManifest.xml -A "$TMP/assets" "$TMP/res.zip"
if [[ -n "${ECJ:-}" ]]; then
 java -jar "$ECJ" -proc:none -8 -encoding UTF-8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d "$TMP/classes" android/Editor.java
else
 javac -source 8 -target 8 -encoding UTF-8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d "$TMP/classes" android/Editor.java
fi
"$BT/d8" --min-api 26 --lib "$JAR" --output "$TMP/dex" "$TMP"/classes/kr/k7m/scenekit/*.class
(cd "$TMP/dex"; zip -q "$TMP/raw.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$TMP/raw.apk" "$TMP/aligned.apk"
if [ -z "${KS:-}" ]; then
 KS="$HOME/.scenekit/debug.p12"
 mkdir -p "$(dirname "$KS")"
 export KS_PASS=android
 if [ ! -e "$KS" ]; then
  keytool -genkeypair -storetype PKCS12 -keystore "$KS" -alias scenekit -storepass:env KS_PASS -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=SceneKit local build"
 fi
fi
APK="dist/SceneKit-5.0-android.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass env:KS_PASS --v4-signing-enabled false --out "$APK" "$TMP/aligned.apk"
"$BT/apksigner" verify -v "$APK"
