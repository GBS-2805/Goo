#!/usr/bin/env bash
# GitHub Actions helper: installs the Android command line tools and Kotlin
# compiler, then calls ./build.sh to produce dist/Goo-debug.apk.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

: "${JAVA_HOME:?JAVA_HOME must point to JDK 17}"
mkdir -p toolchain/android-sdk/cmdline-tools
ln -sfn "$JAVA_HOME" toolchain/jdk17

if [ ! -d toolchain/android-sdk/cmdline-tools/latest ]; then
  curl -sSL -o /tmp/cmdline-tools.zip "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
  rm -rf /tmp/ct && mkdir -p /tmp/ct
  unzip -q /tmp/cmdline-tools.zip -d /tmp/ct
  mv /tmp/ct/cmdline-tools toolchain/android-sdk/cmdline-tools/latest
fi
SDK="$ROOT/toolchain/android-sdk"
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null 2>&1 || true
"$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --install "platforms;android-36" "build-tools;36.0.0" >/dev/null

if [ ! -x toolchain/kotlinc/bin/kotlinc ]; then
  curl -sSL -o /tmp/kotlin.zip "https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip"
  unzip -q /tmp/kotlin.zip -d toolchain
fi

./build.sh
ls -l dist/Goo-debug.apk
