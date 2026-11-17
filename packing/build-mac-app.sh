#!/bin/bash
# ==============================================================================
# BoviniShell macOS 极致裁剪原生打包脚本 (采用 jpackage + jlink 优化运行时)
# 输出: 轻量级 DMG 镜像与 PKG 安装包 (大幅裁剪无用运行时模块，剥离调试符号与头文件)
# ==============================================================================

set -euo pipefail

# 切换到项目根目录，以便脚本可以在任何地方运行
cd "$(dirname "$0")/.." || exit 1

PACKAGE_TYPE="${1:-pkg}" # 支持指定 pkg 或 dmg
APP_VERSION="${2:-1.0.0}"

echo "============================================================"
echo " 正在构建 BoviniShell macOS 原生软件包: ${APP_VERSION} (格式: ${PACKAGE_TYPE})"
echo "============================================================"

echo "=== 1. 开始构建 Maven Shaded Fat JAR ==="
./mvnw clean package -DskipTests

FAT_JAR="target/BoviniShell-${APP_VERSION}-fat.jar"
if [ ! -f "$FAT_JAR" ]; then
    FAT_JAR="target/BoviniShell-1.0.0-fat.jar"
fi
if [ ! -f "$FAT_JAR" ]; then
    echo "错误: 未找到 Fat JAR: $FAT_JAR"
    exit 1
fi

echo ""
echo "=== 2. 准备 jpackage 打包输入目录 ==="
rm -rf target/pkg target/jpackage-input
mkdir -p target/pkg target/jpackage-input
cp "$FAT_JAR" target/jpackage-input/BoviniShell.jar

# 精确裁剪运行时所需的核心模块，剔除 java.sql 等无用模块
APP_MODULES="java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported"

echo ""
echo "=== 3. 运行 jpackage 执行运行时瘦身与原生打包 ==="
jpackage \
  --type "${PACKAGE_TYPE}" \
  --dest target/pkg \
  --input target/jpackage-input \
  --icon src/main/resources/icon/app/bovinishell.icns \
  --name "BoviniShell" \
  --main-jar BoviniShell.jar \
  --main-class com.jgl.bovinishell.BoviniShellLauncher \
  --add-modules "${APP_MODULES}" \
  --jlink-options "--strip-debug --no-header-files --no-man-pages --compress=zip-6" \
  --java-options "-Dfile.encoding=UTF-8" \
  --java-options "-Dapple.awt.application.appearance=system" \
  --java-options "-Dapple.laf.useScreenMenuBar=true" \
  --java-options "-XX:+UseG1GC" \
  --java-options "-XX:+UseStringDeduplication" \
  --mac-package-name "BoviniShell" \
  --app-version "${APP_VERSION}" \
  --vendor "JGL"

echo ""
echo "=== 🎉 macOS 原生客户端打包瘦身完成！==="
echo "1. 独立可执行 Fat JAR: $FAT_JAR ($(du -sh "$FAT_JAR" | cut -f1))"
echo "2. 原生安装分发包: target/pkg/ ($(ls -lh target/pkg/))"
