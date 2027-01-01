#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(cd .. && pwd)"
SIBLING_BUILD="$(cd ../.. && pwd)/build"

if [ -x "$SIBLING_BUILD/toolchain/bt34/aapt2.exe" ]; then
  AAPT2="$SIBLING_BUILD/toolchain/bt34/aapt2.exe"
else
  AAPT2="${AAPT2:-$(command -v aapt2)}"
fi
if [ -x "$SIBLING_BUILD/toolchain/bt34/zipalign.exe" ]; then
  ZIPALIGN="$SIBLING_BUILD/toolchain/bt34/zipalign.exe"
else
  ZIPALIGN="${ZIPALIGN:-$(command -v zipalign)}"
fi
if [ -x "$SIBLING_BUILD/toolchain/bt34/apksigner.bat" ]; then
  APKSIGNER="$SIBLING_BUILD/toolchain/bt34/apksigner.bat"
else
  APKSIGNER="${APKSIGNER:-$(command -v apksigner)}"
fi
if [ -f "$SIBLING_BUILD/toolchain/android-28/android.jar" ]; then
  ANDROID_JAR="$SIBLING_BUILD/toolchain/android-28/android.jar"
else
  ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
fi
R8JAR="${R8JAR:-$SIBLING_BUILD/toolchain/r8.jar}"
DX="${DX:-/usr/lib/android-sdk/build-tools/debian/dx}"
# 发布签名固定用这把 keystore；缺失时直接报错，避免悄悄生成新证书导致签名不一致
KS="${KS:-$SIBLING_BUILD/Kai-debug.keystore}"
if [ ! -f "$KS" ]; then
  echo "找不到签名用的 keystore：$KS" >&2
  echo "请把发布用的 Kai-debug.keystore 放到仓库上一级目录，或用 KS=/path/to/keystore 指定" >&2
  exit 1
fi
OUT=build

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
"$AAPT2" compile --dir res -o "$OUT/res.zip"
"$AAPT2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml -R "$OUT/res.zip" --java "$OUT/gen" \
  --custom-package com.wrist.deepseek \
  --auto-add-overlay --min-sdk-version 23 --target-sdk-version 28 \
  --version-code 13 --version-name 2.0.0
find java "$OUT/gen" -name '*.java' | sort > "$OUT/sources.txt"
javac --release 8 -encoding UTF-8 -nowarn -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"
if [ -n "$R8JAR" ] && [ -f "$R8JAR" ]; then
  find "$OUT/classes" -name '*.class' | sort > "$OUT/classes.txt"
  java -cp "$R8JAR" com.android.tools.r8.D8 --release --min-api 23 \
    --lib "$ANDROID_JAR" --output "$OUT/dex" @"$OUT/classes.txt"
else
  "$DX" --dex --min-sdk-version=23 --output="$OUT/dex/classes.dex" "$OUT/classes"
fi
( cd "$OUT/dex" && jar -0uf ../base.apk classes.dex )
"$ZIPALIGN" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
"$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/Kei-v2.0.0.apk" "$OUT/aligned.apk"
"$APKSIGNER" verify --print-certs "$OUT/Kei-v2.0.0.apk" | head -4
ls -lh "$OUT/Kei-v2.0.0.apk"
mkdir -p "$ROOT/out"
cp "$OUT/Kei-v2.0.0.apk" "$ROOT/out/Kei-v2.0.0.apk"
