#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
platform="$sdk/platforms/android-35/android.jar"
tools="$sdk/build-tools/35.0.0"
[[ -f "$platform" && -x "$tools/aapt2" ]] || { echo 'Set ANDROID_SDK_ROOT with Android 35 and build-tools 35.0.0.' >&2; exit 1; }
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build
stage=$(mktemp -d "$PWD/build/stage.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/classes" "$stage/dex"
output=build/ha-cmcc-iptv-tv.apk
javac --release 8 -encoding UTF-8 -cp "$platform" -d "$stage/classes" app/src/main/java/io/github/th2006464/hacmcciptv/*.java
jar cf "$stage/app.jar" -C "$stage/classes" .
"$tools/d8" --min-api 23 --lib "$platform" --output "$stage/dex" "$stage/app.jar"
"$tools/aapt2" compile --dir app/src/main/res -o "$stage/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest app/src/main/AndroidManifest.xml \
  --version-code 3 --version-name 0.3.0 -R "$stage/resources.zip" -o "$stage/base.apk"
(cd "$stage/dex" && zip -q "$stage/base.apk" classes.dex)
"$tools/zipalign" -f 4 "$stage/base.apk" "$stage/aligned.apk"
if [[ ! -f build/debug.p12 ]]; then
  keytool -genkeypair -keystore build/debug.p12 -storetype PKCS12 -storepass android \
    -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=HA CMCC IPTV TV'
fi
"$tools/apksigner" sign --ks build/debug.p12 --ks-pass pass:android --ks-key-alias debug \
  --out "$stage/signed.apk" "$stage/aligned.apk"
"$tools/apksigner" verify "$stage/signed.apk"
"$tools/zipalign" -c 4 "$stage/signed.apk"
mv "$stage/signed.apk" "$output"
