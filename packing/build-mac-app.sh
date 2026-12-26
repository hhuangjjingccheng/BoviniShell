#!/bin/bash
# ==============================================================================
# BoviniShell macOS 极致裁剪原生打包脚本 (自包含 JDK 25 精简运行时 + Project Leyden AOT)
# 输出: 轻量级 DMG 镜像与 PKG 安装包 (不依赖目标机器是否安装本机 JDK)
# ==============================================================================

set -euo pipefail

# 切换到项目根目录，以便脚本可以在任何地方运行
cd "$(dirname "$0")/.." || exit 1

# 自动探测并锁定 JDK 25+（即使当前终端默认 JAVA_HOME 仍指向 JDK 21 也能自动切换）
get_java_major() {
    local j_bin="$1"
    if [ -x "$j_bin" ]; then
        "$j_bin" -version 2>&1 | head -n 1 | sed -E 's/.*version "([0-9]+).*/\1/'
    fi
}

CURRENT_MAJOR="$(get_java_major "${JAVA_HOME:-}/bin/java" || true)"
if [ -z "$CURRENT_MAJOR" ] || [ "$CURRENT_MAJOR" -lt 25 ] 2>/dev/null; then
    DETECTED_JDK25=""
    if [ -x "/usr/libexec/java_home" ]; then
        DETECTED_JDK25="$(/usr/libexec/java_home -v 25+ 2>/dev/null || true)"
    fi
    if [ -z "$DETECTED_JDK25" ]; then
        for cand in \
            /Library/Java/JavaVirtualMachines/jdk-25*.jdk/Contents/Home \
            /Library/Java/JavaVirtualMachines/*25*/Contents/Home \
            /opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home \
            /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home; do
            if [ -x "$cand/bin/java" ]; then
                cand_major="$(get_java_major "$cand/bin/java" || true)"
                if [ -n "$cand_major" ] && [ "$cand_major" -ge 25 ] 2>/dev/null; then
                    DETECTED_JDK25="$cand"
                    break
                fi
            fi
        done
    fi
    if [ -z "$DETECTED_JDK25" ]; then
        echo "错误: 构建自包含 macOS 安装包需要本机构建机安装 JDK 25+（产物将内置精简运行时，用户无需安装 JDK）。" >&2
        exit 1
    fi
    export JAVA_HOME="$DETECTED_JDK25"
fi
export PATH="$JAVA_HOME/bin:$PATH"

PACKAGE_TYPE="${1:-pkg}" # 支持指定 pkg 或 dmg
APP_VERSION="${2:-}"
if [ -z "$APP_VERSION" ]; then
    APP_VERSION="$(./mvnw help:evaluate -Dexpression=project.version -q -DforceStdout)"
fi
JPACKAGE_VERSION="$(echo "${APP_VERSION}" | sed -E 's/-.*$//' | sed -E 's/^0\./1./')"
if [[ ! "${JPACKAGE_VERSION}" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
    JPACKAGE_VERSION="1.0.0"
fi

echo "============================================================"
echo " 正在构建 BoviniShell macOS 原生软件包: ${APP_VERSION} (格式: ${PACKAGE_TYPE})"
echo " 构建用 JDK: $(java -version 2>&1 | head -n 1) (${JAVA_HOME})"
echo "============================================================"

echo "=== 1. 开始构建 Maven Shaded Fat JAR ==="
./mvnw clean package -DskipTests -B

FAT_JAR="target/BoviniShell-${APP_VERSION}-fat.jar"
if [ ! -f "$FAT_JAR" ]; then
    FAT_JAR="$(ls target/BoviniShell-*-fat.jar 2>/dev/null | head -n 1 || true)"
fi
if [ -z "$FAT_JAR" ] || [ ! -f "$FAT_JAR" ]; then
    echo "错误: 未找到 Fat JAR: target/BoviniShell-${APP_VERSION}-fat.jar" >&2
    exit 1
fi

echo ""
echo "=== 2. 准备 jpackage 打包输入目录与 JDK 25 Leyden AOT 缓存 ==="
rm -rf target/pkg target/jpackage-input target/runtime
mkdir -p target/pkg target/jpackage-input
cp "$FAT_JAR" target/jpackage-input/BoviniShell-fat.jar

# 精确裁剪运行时所需的核心模块，剔除 java.sql 等无用模块
APP_MODULES="java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported"

"$JAVA_HOME/bin/jlink" \
  --add-modules "${APP_MODULES}" \
  --strip-debug --no-header-files --no-man-pages --compress=zip-6 \
  --output target/runtime

# 使用与打包产物 100% 相同的 jlink 运行时生成 Project Leyden AOT 缓存（JEP 514 + 515）
target/runtime/bin/java \
  -XX:AOTCacheOutput=target/jpackage-input/bovinishell.aot \
  -XX:+UseG1GC \
  -XX:+UseCompactObjectHeaders \
  -XX:+UseStringDeduplication \
  --enable-native-access=ALL-UNNAMED \
  --sun-misc-unsafe-memory-access=allow \
  -Dfile.encoding=UTF-8 \
  -Djava.awt.headless=true \
  -Dbovinishell.aot.train=true \
  -jar target/jpackage-input/BoviniShell-fat.jar || {
    echo "警告: Leyden AOT 预训练跳过，降级为普通启动"
    rm -f target/jpackage-input/bovinishell.aot target/jpackage-input/*.aot.config
  }
rm -f target/jpackage-input/*.aot.config

echo ""
echo "=== 3. 运行 jpackage 执行运行时瘦身与原生打包 ==="
"$JAVA_HOME/bin/jpackage" \
  --type "${PACKAGE_TYPE}" \
  --dest target/pkg \
  --input target/jpackage-input \
  --runtime-image target/runtime \
  --icon src/main/resources/icon/app/bovinishell.icns \
  --name "BoviniShell" \
  --main-jar BoviniShell-fat.jar \
  --main-class com.jgl.bovinishell.BoviniShellLauncher \
  --java-options "-Dfile.encoding=UTF-8" \
  --java-options "--enable-native-access=ALL-UNNAMED" \
  --java-options "--sun-misc-unsafe-memory-access=allow" \
  --java-options "-Dapple.awt.application.appearance=system" \
  --java-options "-Dapple.laf.useScreenMenuBar=true" \
  --java-options "-XX:+UseG1GC" \
  --java-options "-XX:+UseCompactObjectHeaders" \
  --java-options "-XX:+UseStringDeduplication" \
  --java-options "-XX:AOTMode=auto" \
  --java-options '-XX:AOTCache=$APPDIR/bovinishell.aot' \
  --mac-package-name "BoviniShell" \
  --app-version "${JPACKAGE_VERSION}" \
  --vendor "JGL"

echo ""
echo "=== 🎉 macOS 原生客户端打包瘦身完成！==="
echo "1. 独立可执行 Fat JAR: $FAT_JAR ($(du -sh "$FAT_JAR" | cut -f1))"
echo "2. 原生安装分发包: target/pkg/ ($(ls -lh target/pkg/))"
