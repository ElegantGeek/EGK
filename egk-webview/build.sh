#!/usr/bin/env bash
# EGK WebView 独立构建脚本：依赖根 EGK 已构建的 dist/egk-<egkCoreVersion>.jar
# 生成：egk-webview-<版本>.jar / egk-webview-xposed-<版本>.jar（D8 校验）+ 完整源码包
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
PARENT=$(cd "$ROOT/.." && pwd)
ANDROID_HOME=${ANDROID_HOME:-/home/user/android-sdk}
ANDROID_JAR=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-33/android.jar}
BT=${BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}
D8_JAR=${D8_JAR:-$BT/lib/d8.jar}
LIBXPOSED_JAR=${LIBXPOSED_JAR:-$PARENT/libs/libxposed-api-102.jar}

pick_jdk() {
  local c v
  for c in "${JAVA_HOME:-}" "/home/user/jdk-17.0.13+11" "/home/user/jdk"; do
    [[ -n "$c" && -x "$c/bin/javac" && -x "$c/bin/java" ]] || continue
    v=$("$c/bin/java" -version 2>&1 | awk -F'"' '/version/ {print $2}' | cut -d. -f1 || true)
    if [[ "$v" =~ ^[0-9]+$ ]] && (( v >= 17 )); then
      printf '%s\n' "$c"
      return 0
    fi
  done
  return 1
}
JDK=$(pick_jdk) || { echo "FAIL: 需要 JDK 17+" >&2; exit 1; }
[[ -f "$ANDROID_JAR" ]] || { echo "FAIL: missing $ANDROID_JAR" >&2; exit 1; }
[[ -f "$LIBXPOSED_JAR" ]] || { echo "FAIL: missing $LIBXPOSED_JAR" >&2; exit 1; }

ver() { sed -n "s/^$1=//p" "$ROOT/version.properties" | tr -d '\r'; }
VERSION_NAME=$(ver versionName)
VERSION_CODE=$(ver versionCode)
EGK_CORE_VERSION=$(ver egkCoreVersion)
[[ -n "$VERSION_NAME" && "$VERSION_CODE" =~ ^[0-9]+$ && -n "$EGK_CORE_VERSION" ]] || {
  echo "FAIL: version.properties 缺少 versionName/versionCode/egkCoreVersion" >&2; exit 1; }

EGK_CORE_JAR="$PARENT/dist/egk-$EGK_CORE_VERSION.jar"
if [[ ! -f "$EGK_CORE_JAR" ]]; then
  echo "FAIL: 未找到 EGK 核心 jar：$EGK_CORE_JAR（请先在根目录运行 bash build.sh）" >&2
  exit 1
fi

BUILD=$ROOT/build
OUT=$ROOT/dist
rm -rf "$BUILD"
mkdir -p "$BUILD/core" "$BUILD/xposed" "$BUILD/d8" "$OUT"
rm -f "$OUT"/egk-webview-* "$ROOT/egk-webview-v$VERSION_NAME.zip"

cat > "$BUILD/MANIFEST.MF" <<EOF
Manifest-Version: 1.0
Implementation-Title: EGK WebView
Implementation-Version: $VERSION_NAME
Build-Number: $VERSION_CODE
EOF

# 1) 纯 SDK helper（不依赖 libxposed，仅依赖 EGK 核心）
find "$ROOT/sdk/src/main/java" -name '*.java' | sort > "$BUILD/core-sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR:$EGK_CORE_JAR" \
  -d "$BUILD/core" @"$BUILD/core-sources.txt"
"$JDK/bin/jar" cfm "$OUT/egk-webview-$VERSION_NAME.jar" "$BUILD/MANIFEST.MF" -C "$BUILD/core" .

# 2) Xposed 适配层（编译期依赖 libxposed API 102 + EGK 核心 + helper，不打进核心 helper）
find "$ROOT/sdk/src/xposed/java" -name '*.java' | sort > "$BUILD/xposed-sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR:$LIBXPOSED_JAR:$EGK_CORE_JAR:$OUT/egk-webview-$VERSION_NAME.jar" \
  -d "$BUILD/xposed" @"$BUILD/xposed-sources.txt"
"$JDK/bin/jar" cfm "$OUT/egk-webview-xposed-$VERSION_NAME.jar" "$BUILD/MANIFEST.MF" -C "$BUILD/xposed" .

# 3) D8 校验（min-api 26）
if [[ -f "$D8_JAR" ]]; then
  "$JDK/bin/java" -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 26 \
    --output "$BUILD/d8" "$OUT/egk-webview-$VERSION_NAME.jar" "$OUT/egk-webview-xposed-$VERSION_NAME.jar"
  [[ -f "$BUILD/d8/classes.dex" ]] || { echo "FAIL: D8 produced no dex" >&2; exit 1; }
else
  echo "FAIL: D8 jar not found ($D8_JAR)" >&2; exit 1
fi

# 4) 完整源码包（单根 egk-webview/，含 README、build.sh、version.properties、sdk/、dist/ 两个 jar）
PKG=$BUILD/pkg/egk-webview
mkdir -p "$PKG"
cp -a README.md build.sh version.properties sdk "$PKG"/
mkdir -p "$PKG/dist"
cp -a "$OUT/egk-webview-$VERSION_NAME.jar" "$OUT/egk-webview-xposed-$VERSION_NAME.jar" "$PKG/dist/"
( cd "$BUILD/pkg" && zip -q -r "$ROOT/egk-webview-v$VERSION_NAME.zip" egk-webview )

echo "== EGK WebView $VERSION_NAME (core $EGK_CORE_VERSION) dist =="
ls -l "$OUT" "$ROOT/egk-webview-v$VERSION_NAME.zip"