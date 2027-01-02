#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(cd .. && pwd)"
SIBLING_BUILD="$(cd ../.. && pwd)/build"
# 工具链优先取仓库内 build/toolchain，其次取仓库上一级
TC="${TC:-$ROOT/build/toolchain}"
[ -d "$TC" ] || TC="$SIBLING_BUILD/toolchain"
VERSION_CODE=14
VERSION_NAME=2.1.0
APK_NAME="Kei-v${VERSION_NAME}.apk"

if [ -x "$TC/aapt2" ]; then
  AAPT2="$TC/aapt2"
else
  AAPT2="${AAPT2:-$(command -v aapt2)}"
fi
if [ -f "$TC/zipalign.py" ]; then
  ZIPALIGN="python3 $TC/zipalign.py"
else
  ZIPALIGN="${ZIPALIGN:-$(command -v zipalign)}"
fi
if [ -f "$TC/bt35/apksigner.jar" ]; then
  APKSIGNER="java -jar $TC/bt35/apksigner.jar"
else
  APKSIGNER="${APKSIGNER:-$(command -v apksigner)}"
fi
if [ -f "$TC/android-28/android.jar" ]; then
  ANDROID_JAR="$TC/android-28/android.jar"
else
  ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
fi
R8JAR="${R8JAR:-$TC/bt35/d8.jar}"
DX="${DX:-/usr/lib/android-sdk/build-tools/debian/dx}"
# 发布签名固定用这把 keystore；缺失时直接报错，避免悄悄生成新证书导致签名不一致
# 沿用历史文件名 Kai-debug.keystore；改名等于换签名，旧版用户将无法覆盖升级
if [ -z "${KS:-}" ]; then
  for cand in "$SIBLING_BUILD/Kai-debug.keystore" \
              "$(dirname "$SIBLING_BUILD")/Kai-debug.keystore" \
              "$ROOT/Kai-debug.keystore"; do
    [ -f "$cand" ] && { KS="$cand"; break; }
  done
fi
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
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"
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
eval "$ZIPALIGN" "$OUT/base.apk" "$OUT/aligned.apk"
eval "$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
eval "$APKSIGNER" verify --print-certs "$OUT/$APK_NAME" | head -4
ls -lh "$OUT/$APK_NAME"
mkdir -p "$ROOT/out"
cp "$OUT/$APK_NAME" "$ROOT/out/$APK_NAME"
echo "产物：$ROOT/out/$APK_NAME"
