#!/bin/bash
# 命令行打包脚本，不依赖 Gradle
# 流程：aapt 生成 R.java -> javac 编译 -> d8 转 dex -> aapt 打包 -> zipalign -> apksigner 签名
# 需要：Android SDK（build-tools + 任一 platform）、JDK 9+（用 javac --release 8）、一个签名 keystore
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"

# 应用名与版本：这条打包路线的唯一版本来源，会写进 APK
APP_NAME="MyCode"
VERSION_NAME="1.0"
VERSION_CODE=1
MIN_SDK=24
TARGET_SDK=34

KS="${KEYSTORE:-$ROOT/keystore/debug.keystore}"
KS_ALIAS="${KS_ALIAS:-androiddebug}"
KS_PASS="${KS_PASS:-android}"

# 首次运行时自动生成调试签名，证书身份保持中性；keystore 不入库（见 .gitignore）
if [ ! -f "$KS" ]; then
  if ! command -v keytool >/dev/null 2>&1; then
    echo "错误：未找到 keytool（来自 JDK），无法生成签名密钥库" >&2
    exit 1
  fi
  echo "未找到 keystore，正在生成 $KS ..."
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 \
    -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Android Debug, O=Android, C=US" >/dev/null 2>&1
  echo "已生成调试证书（CN=Android Debug），仅供本地调试签名使用"
fi

# SDK 定位顺序：ANDROID_SDK -> ANDROID_HOME -> /usr/lib/android-sdk
SDK_ROOT="${ANDROID_SDK:-${ANDROID_HOME:-/usr/lib/android-sdk}}"
if [ ! -d "$SDK_ROOT" ]; then
  echo "错误：找不到 Android SDK（$SDK_ROOT），请用 ANDROID_SDK 指定" >&2
  exit 1
fi

# 未显式指定时自动取已安装的最高版本，避免写死 build-tools / platform 版本号
if [ -z "${BUILD_TOOLS:-}" ]; then
  BUILD_TOOLS="$(ls -d "$SDK_ROOT"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [ -z "${PLATFORM:-}" ]; then
  PLATFORM="$(ls -d "$SDK_ROOT"/platforms/android-* 2>/dev/null \
    | grep -E '/android-[0-9]+$' | sort -V | tail -n 1 || true)"
fi

if [ -z "$BUILD_TOOLS" ] || [ ! -x "$BUILD_TOOLS/aapt" ]; then
  echo "错误：$SDK_ROOT/build-tools 下没有可用的 build-tools" >&2
  exit 1
fi
if [ -z "$PLATFORM" ] || [ ! -f "$PLATFORM/android.jar" ]; then
  echo "错误：$SDK_ROOT/platforms 下没有可用的 platform（缺 android.jar）" >&2
  exit 1
fi

ANDROID_JAR="$PLATFORM/android.jar"

GEN="$ROOT/build/gen"
OBJ="$ROOT/build/obj"
DEX="$ROOT/build/dex"
APK="$ROOT/build/apk"
SRC="$ROOT/src/main"

# aapt 不读 build.gradle，版本号与 SDK 范围必须在这里注入，
# 否则打出的包 versionCode / versionName / targetSdkVersion 全为空，Android 14+ 直接拒绝安装
VER_FLAGS=(--min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
           --version-code "$VERSION_CODE" --version-name "$VERSION_NAME")

echo "SDK:  $BUILD_TOOLS"
echo "平台: $PLATFORM"
echo "版本: $APP_NAME $VERSION_NAME ($VERSION_CODE)，minSdk $MIN_SDK / targetSdk $TARGET_SDK"
echo

rm -rf "$GEN" "$OBJ" "$DEX" "$APK"
mkdir -p "$GEN" "$OBJ" "$DEX" "$APK"

echo "[1/6] 生成 R.java ..."
"$BUILD_TOOLS/aapt" package -f -m -J "$GEN" -S "$SRC/res" -I "$ANDROID_JAR" \
  -M "$SRC/AndroidManifest.xml" "${VER_FLAGS[@]}"

echo "[2/6] javac 编译 ..."
javac --release 8 -encoding UTF-8 -nowarn -d "$OBJ" -cp "$ANDROID_JAR" \
  $(find "$SRC/java" -name "*.java") $(find "$GEN" -name "*.java")

echo "[3/6] d8 转 dex ..."
"$BUILD_TOOLS/d8" --min-api "$MIN_SDK" --lib "$ANDROID_JAR" --output "$DEX" \
  $(find "$OBJ" -name "*.class")

echo "[4/6] aapt 打包 ..."
"$BUILD_TOOLS/aapt" package -f -M "$SRC/AndroidManifest.xml" -S "$SRC/res" -I "$ANDROID_JAR" \
  -F "$APK/base.apk" "${VER_FLAGS[@]}"
( cd "$DEX" && "$BUILD_TOOLS/aapt" add "$APK/base.apk" classes.dex )

echo "[5/6] zipalign ..."
"$BUILD_TOOLS/zipalign" -f 4 "$APK/base.apk" "$APK/aligned.apk"

echo "[6/6] 签名 ..."
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KS" --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$APK/${APP_NAME}-${VERSION_NAME}.apk" "$APK/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --print-certs "$APK/${APP_NAME}-${VERSION_NAME}.apk"
"$BUILD_TOOLS/aapt" dump badging "$APK/${APP_NAME}-${VERSION_NAME}.apk" | head -n 1
ls -la "$APK/${APP_NAME}-${VERSION_NAME}.apk"
