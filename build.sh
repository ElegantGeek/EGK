#!/usr/bin/env bash
# EGK 构建脚本：生成版本信息 → javac(Java 8) → jar/aar → D8 校验 → 单测 → 源码包
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
ANDROID_HOME=${ANDROID_HOME:-/home/user/android-sdk}
ANDROID_JAR=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-33/android.jar}
BT=${BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}
D8_JAR=${D8_JAR:-$BT/lib/d8.jar}
LIBXPOSED_JAR=${LIBXPOSED_JAR:-$ROOT/libs/libxposed-api-102.jar}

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
[[ -n "$VERSION_NAME" ]] || { echo "FAIL: versionName empty" >&2; exit 1; }
[[ "$VERSION_CODE" =~ ^[0-9]+$ ]] || { echo "FAIL: versionCode must be numeric" >&2; exit 1; }

BUILD=$ROOT/build
OUT=$ROOT/dist
rm -rf "$BUILD"
mkdir -p "$BUILD/core" "$BUILD/xposed" "$BUILD/sample" "$BUILD/test" "$BUILD/aar" "$BUILD/d8" "$OUT"
rm -f "$OUT"/egk-* "$ROOT/EGK-v$VERSION_NAME.zip"

# 0) 注入版本
cat > "$ROOT/sdk/src/main/java/io/github/elegantgeek/egk/EgkBuildInfo.java" <<EOF
package io.github.elegantgeek.egk;

/** 构建时由 build.sh 从 version.properties 生成，请勿手改。 */
final class EgkBuildInfo {
    static final String VERSION_NAME = "$VERSION_NAME";
    static final int VERSION_CODE = $VERSION_CODE;

    private EgkBuildInfo() {
    }
}
EOF

cat > "$BUILD/MANIFEST.MF" <<EOF
Manifest-Version: 1.0
Implementation-Title: EGK
Implementation-Version: $VERSION_NAME
Build-Number: $VERSION_CODE
EOF

# 1) 核心库（不依赖 libxposed）
find "$ROOT/sdk/src/main/java" -name '*.java' | sort > "$BUILD/core-sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD/core" @"$BUILD/core-sources.txt"
"$JDK/bin/jar" cfm "$OUT/egk-$VERSION_NAME.jar" "$BUILD/MANIFEST.MF" -C "$BUILD/core" .

# 2) Xposed 适配层（编译期依赖 libxposed API 102，不打进核心 jar）
find "$ROOT/sdk/src/xposed/java" -name '*.java' | sort > "$BUILD/xposed-sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR:$LIBXPOSED_JAR:$BUILD/core" \
  -d "$BUILD/xposed" @"$BUILD/xposed-sources.txt"
"$JDK/bin/jar" cfm "$OUT/egk-xposed-$VERSION_NAME.jar" "$BUILD/MANIFEST.MF" -C "$BUILD/xposed" .

# 3) AAR（核心库 + AndroidManifest + consumer proguard.txt：内置 EgkKeepAliveService 声明）
cp "$ROOT/sdk/src/main/AndroidManifest.xml" "$BUILD/aar/AndroidManifest.xml"
cp "$OUT/egk-$VERSION_NAME.jar" "$BUILD/aar/classes.jar"
cp "$ROOT/egk-consumer-rules.pro" "$BUILD/aar/proguard.txt"
( cd "$BUILD/aar" && "$JDK/bin/jar" cf "$OUT/egk-$VERSION_NAME.aar" \
    AndroidManifest.xml classes.jar proguard.txt )

# 4) D8 校验（min-api 26），确保宿主 D8/R8 可直接消费核心库与 Xposed 适配层
if [[ -f "$D8_JAR" ]]; then
  "$JDK/bin/java" -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 26 \
    --output "$BUILD/d8" "$OUT/egk-$VERSION_NAME.jar" "$OUT/egk-xposed-$VERSION_NAME.jar"
  [[ -f "$BUILD/d8/classes.dex" ]] || { echo "FAIL: D8 produced no dex" >&2; exit 1; }
else
  echo "WARN: D8 jar not found ($D8_JAR), skip dex check" >&2
fi

# 5) 示例编译检查（不打包）
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR:$LIBXPOSED_JAR:$OUT/egk-$VERSION_NAME.jar:$OUT/egk-xposed-$VERSION_NAME.jar" \
  -d "$BUILD/sample" "$ROOT"/sample/*.java

# 6) 纯 JVM 单测
find "$ROOT/tests/src" -name '*.java' | sort > "$BUILD/test-sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 8 -Xlint:-options \
  -classpath "$ANDROID_JAR:$OUT/egk-$VERSION_NAME.jar" \
  -d "$BUILD/test" @"$BUILD/test-sources.txt"
for t in EgkBackoffTest EgkConfigTest EgkLanAddressTest EgkDiagnosticsTest EgkServiceResolverTest EgkPowerGuideTest; do
  "$JDK/bin/java" -cp "$BUILD/test:$OUT/egk-$VERSION_NAME.jar:$ANDROID_JAR" \
      "io.github.elegantgeek.egk.$t"
done

# 7) SDK 源码包 + SDK 完整工程包（单根 EGK/；skill/ 为独立子项目，不随 SDK 打包；排除 build/ 与私有文件）
PKG=$BUILD/pkg/EGK
rm -rf "$BUILD/pkg" "$OUT/egk-source-$VERSION_NAME.zip" "$ROOT/EGK-v$VERSION_NAME.zip"
mkdir -p "$PKG"
cp -a README.md NOTICE.md egk-consumer-rules.pro build.sh version.properties sdk sample tests libs "$PKG"/
( cd "$BUILD/pkg" && zip -q -r "$OUT/egk-source-$VERSION_NAME.zip" EGK )
mkdir -p "$PKG/dist"
cp -a "$OUT"/. "$PKG/dist"/
( cd "$BUILD/pkg" && zip -q -r "$ROOT/EGK-v$VERSION_NAME.zip" EGK )

echo "== EGK $VERSION_NAME dist =="
ls -l "$OUT" "$ROOT/EGK-v$VERSION_NAME.zip"