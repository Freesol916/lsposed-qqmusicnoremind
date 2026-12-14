#!/bin/bash
# 全局简洁横幅（ColorOS 17）LSPosed 模块 —— 无 Gradle 构建脚本
#
# 依赖：
#   aapt2 / zipalign / apksigner（Android build-tools 或 Debian 的 aapt2、apksigner 包）
#   JDK 11+、Android SDK platform android.jar、d8.jar、libxposed API 102 的 classes
#
# 可用环境变量覆盖：
#   ANDROID_JAR   platform android.jar（默认取 $SDK/android-12/android.jar）
#   JAVAJAR       编译/校验用 android.jar（默认 $SDK/android-36/android.jar）
#   D8_JAR        d8.jar（默认 $SDK/android-14/lib/d8.jar）
#   LIBX_CLASSES  libxposed api 102 的 classes 目录
#   KEYSTORE      签名用 jks（不存在则自动生成）
set -euo pipefail

BASE=$(cd "$(dirname "$0")" && pwd)
MOD=$BASE/module
OUT=$BASE/build/out
SDK=${SDK:-$BASE/build/sdk}
ANDROID_JAR=${ANDROID_JAR:-$SDK/android-12/android.jar}
JAVAJAR=${JAVAJAR:-$SDK/android-36/android.jar}
D8_JAR=${D8_JAR:-$SDK/android-14/lib/d8.jar}
LIBX_CLASSES=${LIBX_CLASSES:-$BASE/build/libs/x/classes}
KEYSTORE=${KEYSTORE:-$BASE/build/dsh.jks}
A2=${A2:-aapt2}

for f in "$ANDROID_JAR" "$JAVAJAR" "$D8_JAR"; do
  [ -f "$f" ] || { echo "缺少 $f（用 SDK=/ANDROID_JAR=/JAVAJAR=/D8_JAR= 指定）" >&2; exit 1; }
done
[ -d "$LIBX_CLASSES" ] || { echo "缺少 libxposed classes：$LIBX_CLASSES" >&2; exit 1; }

rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== 1. 编译资源"
"$A2" compile --dir "$MOD/res" -o "$OUT/res.zip"

echo "== 2. 链接 APK + R.java"
"$A2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" --manifest "$MOD/AndroidManifest.xml" \
  --java "$OUT/gen" --min-sdk-version 29 --target-sdk-version 34 "$OUT/res.zip"

echo "== 3. javac"
find "$MOD/src" -name '*.java' > "$OUT/sources.txt"
find "$OUT/gen" -name 'R.java' >> "$OUT/sources.txt"
javac --release 11 -Xlint:-options -nowarn -cp "$JAVAJAR:$LIBX_CLASSES" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== 4. d8"
java -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 29 \
  --lib "$JAVAJAR" --lib "$LIBX_CLASSES" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "== 5. 组装 APK"
cp "$OUT/unsigned.apk" "$OUT/merged.apk"
(cd "$OUT/dex" && zip -q -X ../merged.apk classes.dex)
(cd "$MOD" && zip -q -X -r "$OUT/merged.apk" META-INF/xposed)

echo "== 6. 对齐 + 签名"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -alias dsh -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass dshmodule -keypass dshmodule \
    -dname "CN=DSH, OU=Module, O=DSH, L=CN, C=CN" >/dev/null 2>&1
fi
mkdir -p "$BASE/dist"
zipalign -f -p 4 "$OUT/merged.apk" "$OUT/aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:dshmodule --key-pass pass:dshmodule \
  --out "$BASE/dist/qqmusicnoremind-$("$A2" dump badging "$OUT/aligned.apk" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1).apk" "$OUT/aligned.apk"
ls -l "$BASE/dist/"
