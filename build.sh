#!/usr/bin/env bash
# Builds Goo with the local JDK 17 + Android SDK (aapt2 + kotlinc + d8 + apksigner).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS="$ROOT/toolchain"
SDK="$TOOLS/android-sdk"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
export JAVA_HOME="$TOOLS/jdk17"
export PATH="$JAVA_HOME/bin:$SDK/platform-tools:$BT:$PATH"
KOTLINC="$TOOLS/kotlinc/bin/kotlinc"
KSTDLIB="$TOOLS/kotlinc/lib/kotlin-stdlib.jar"

OUT="$ROOT/build"
APP="$ROOT/app"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$ROOT/dist" "$ROOT/keystore"

echo "== aapt2 compile/link"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$APP/AndroidManifest.xml" \
  -R "$OUT/res.zip" --java "$OUT/gen" --auto-add-overlay \
  --min-sdk-version 26 --target-sdk-version 36 --version-code 1 --version-name 1.0

echo "== R.java"
javac -cp "$JAR" -d "$OUT/classes" "$OUT/gen/com/goo/app/R.java"

echo "== kotlinc"
"$KOTLINC" "$APP/java" -cp "$JAR:$OUT/classes" -d "$OUT/classes" -jvm-target 17 -nowarn

echo "== d8"
"$BT/d8" --release --lib "$JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$KSTDLIB"

echo "== package"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/unaligned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

KS="$ROOT/keystore/goo-debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -storepass android -keypass android -alias goo \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Goo Debug, O=Goo, C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias goo \
  --out "$ROOT/dist/Goo-debug.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$ROOT/dist/Goo-debug.apk" | head -5
ls -l "$ROOT/dist/Goo-debug.apk"
du -h "$ROOT/dist/Goo-debug.apk"
