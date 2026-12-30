#!/usr/bin/env bash
# Manual single-process build: aapt2 + javac + d8 + zipalign + apksigner.
# No Gradle, so no Gradle daemon/helper loopback permission prompts.
# Changelog
# 0.8.0: version bump.
# 0.7.0: version bump.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="$HOME/workspace/android-dev/sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
JDK="$HOME/workspace/android-dev/jdk"
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"

VERSION_NAME="0.8.0"
VERSION_CODE="12"
OUT_APK="$ROOT/dist/pocket-sky-$VERSION_NAME.apk"

cd "$ROOT"
rm -rf build dist
mkdir -p build/gen build/classes build/dex dist

"$BT/aapt2" compile --dir res -o build/res.zip

"$BT/aapt2" link \
  -o build/unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  -A assets \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  build/res.zip

find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 \
  -classpath "$ANDROID_JAR" \
  -d build/classes \
  @build/sources.txt

# shellcheck disable=SC2046
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 \
  --output build/dex \
  $(find build/classes -name '*.class')

(cd build/dex && zip -q ../unsigned.apk classes.dex)

"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore \
    -alias androiddebugkey -storepass android -keypass android \
    -dname "CN=Android Debug,O=Android,C=US" \
    -keyalg RSA -keysize 2048 -validity 10000
fi

"$BT/apksigner" sign \
  --ks debug.keystore \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT_APK" \
  build/aligned.apk

"$BT/apksigner" verify --verbose "$OUT_APK"
"$BT/aapt" dump badging "$OUT_APK" | head -5
echo "Permissions:"
"$BT/aapt" dump permissions "$OUT_APK" || true
ls -lh "$OUT_APK"
