#!/usr/bin/env bash
# Build the Queue Dialer Android APK using the manual aapt2 + d8 toolchain.
# No Gradle required. Usage: ./build.sh [debug|release]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
SRC="$APP/src/main"
BUILD="$ROOT/build"
OUT="$ROOT/output"
GEN="$BUILD/gen"
CLASSES="$BUILD/classes"

SDK="${ANDROID_SDK_ROOT:-$ANDROID_HOME:-/c/Users/isaac/AppData/Local/Android/Sdk}"
BT="$SDK/build-tools/36.0.0"
PLATFORM="$SDK/platforms/android-34"
MDC_JAR="$ROOT/../../tmp/mdc.jar"
if [ ! -f "$MDC_JAR" ]; then MDC_JAR="/tmp/mdc.jar"; fi

JAVA_HOME="${JAVA_HOME:-/c/Program Files/Eclipse Adoptium/jdk-21.0.13.9-hotspot}"
export JAVA_HOME PATH="$JAVA_HOME/bin:$BT:$PLATFORM/bin:$PATH"

MODE="${1:-debug}"
AAPT="$BT/aapt2.exe"
D8="$BT/d8.bat"
ZIPALIGN="$BT/zipalign.exe"
APKSIGNER="$BT/apksigner.bat"

rm -rf "$BUILD" "$OUT"
mkdir -p "$GEN" "$CLASSES" "$OUT"

# ---------------------------------------------------------------- resources
echo ">> Compiling resources"
"$AAPT" compile \
  --dir "$SRC/res" \
  -o "$GEN/compiled_res.zip" \
  --output-text-symbols "$GEN/res_symbols.txt" \
  --pseudo-localize

echo ">> Linking resources"
"$AAPT" link \
  -z \
  --version-code 1 --version-name "1.0" \
  -I "$PLATFORM/android.jar" \
  -A "$SRC/assets" \
  --java "$GEN" \
  --manifest "$SRC/AndroidManifest.xml" \
  -o "$BUILD/resources.apk" \
  "$GEN/compiled_res.zip"

# ---------------------------------------------------------------- Java
echo ">> Compiling Java"
find "$SRC/java" -name '*.java' > "$GEN/sources.txt"
javac -encoding UTF-8 -d "$CLASSES" \
  -cp "$PLATFORM/android.jar:$MDC_JAR" \
  @("$GEN/sources.txt")

# ---------------------------------------------------------------- Dex
echo ">> Dexing"
"$D8" --release --output "$BUILD/dex" \
  --lib "$PLATFORM/android.jar" \
  "$CLASSES"/*.class

# ---------------------------------------------------------------- Package
echo ">> Packaging"
cp "$BUILD/resources.apk" "$BUILD/app-unsigned.apk"
cd "$BUILD"
unzip -q -o app-unsigned.apk -d apk_contents
rm -f app-unsigned.apk
cp dex apk_contents/classes.dex
# strip the aapt-generated placeholder so only our classes.dex remains
rm -f apk_contents/classes2.dex apk_contents/classes3.dex 2>/dev/null || true
rm -f apk_contents/META-INF/MANIFEST.MF 2>/dev/null || true
(cd apk_contents && zip -q -X -r ../raw.apk .)
cd "$ROOT"

echo ">> Aligning"
"$ZIPALIGN" -f -p -P 4096 -z 4 "$BUILD/raw.apk" "$BUILD/aligned.apk"

# ---------------------------------------------------------------- Sign
echo ">> Signing"
KEY="$ROOT/keystore/debug.keystore"
if [ ! -f "$KEY" ]; then
  keytool -genkey -keystore "$KEY" -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" -storepass android -keypass android -noprompt
fi
"$APKSIGNER" sign --ks "$KEY" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android "$BUILD/aligned.apk" "$OUT/queue-dialer.apk"

echo ">> Done: $OUT/queue-dialer.apk"
ls -la "$OUT/queue-dialer.apk"