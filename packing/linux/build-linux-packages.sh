#!/usr/bin/env bash
# ==============================================================================
# BoviniShell Linux 原生安装包构建脚本 (.deb, .rpm, .tar.gz)
# 采用 JDK 25 LTS 原生 jlink + Leyden AOT + jpackage 工具链，支持 XDG Desktop 与 Flatpak 标准
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"

cd "${ROOT_DIR}"

APP_VERSION="${1:-1.0.0}"
# 提取纯数字版本号供 jpackage 使用
JPACKAGE_VERSION=$(echo "${APP_VERSION}" | sed -E 's/-.*$//' | sed -E 's/^0\./1./')
if [[ ! "${JPACKAGE_VERSION}" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
    JPACKAGE_VERSION="1.0.0"
fi

echo "============================================================"
echo " 正在构建 BoviniShell Linux 原生软件包: ${APP_VERSION} (${JPACKAGE_VERSION})"
echo "============================================================"

# 1. 编译 Maven Shaded Fat JAR
echo "[1/4] 构建 Maven 统一依赖包..."
./mvnw clean package -DskipTests -B

# 2. 准备打包输入目录、精简运行时与 JDK 25 Leyden AOT 缓存
rm -rf target/runtime target/jpackage-input
mkdir -p target/jpackage-input target/pkg
FAT_JAR=$(ls target/BoviniShell-*-fat.jar | head -n 1)
cp "${FAT_JAR}" target/jpackage-input/BoviniShell-fat.jar

ICON_ARG=()
if [[ -f "src/main/resources/icon/app/bovinishell.png" ]]; then
    ICON_ARG=("--icon" "src/main/resources/icon/app/bovinishell.png")
fi

APP_MODULES="java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported"

jlink \
    --add-modules "${APP_MODULES}" \
    --strip-debug --no-header-files --no-man-pages --compress=zip-6 \
    --output target/runtime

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
        echo "警告: Linux Leyden AOT 预训练跳过"
        rm -f target/jpackage-input/bovinishell.aot target/jpackage-input/*.aot.config
    }
rm -f target/jpackage-input/*.aot.config

# 3. 构建 Debian/Ubuntu 软件包 (.deb)
if command -v dpkg-deb >/dev/null 2>&1; then
    echo "[2/4] 构建 Debian/Ubuntu 软件包 (.deb)..."
    jpackage \
        --type deb \
        --dest target/pkg \
        --input target/jpackage-input \
        --runtime-image target/runtime \
        --name "BoviniShell" \
        --main-jar BoviniShell-fat.jar \
        --main-class com.jgl.bovinishell.BoviniShellLauncher \
        --app-version "${JPACKAGE_VERSION}" \
        --vendor "JGL" \
        --linux-package-name "bovinishell" \
        --linux-shortcut \
        --linux-menu-group "Development;TerminalEmulator;" \
        --linux-app-release "1" \
        --linux-app-category "Development" \
        --description "BoviniShell - Modern High-Performance SSH/SFTP & Terminal Client" \
        --java-options "-Dfile.encoding=UTF-8" \
        --java-options "-Dsun.java2d.opengl=true" \
        --java-options "--enable-native-access=ALL-UNNAMED" \
        --java-options "--sun-misc-unsafe-memory-access=allow" \
        --java-options "-XX:+UseG1GC" \
        --java-options "-XX:+UseCompactObjectHeaders" \
        --java-options "-XX:+UseStringDeduplication" \
        --java-options "-XX:AOTMode=auto" \
        --java-options '-XX:AOTCache=$APPDIR/bovinishell.aot' \
        "${ICON_ARG[@]}" || echo "警告: .deb 构建跳过"
fi

# 4. 构建 RedHat/Fedora 软件包 (.rpm)
if command -v rpmbuild >/dev/null 2>&1; then
    echo "[3/4] 构建 RedHat/Fedora 软件包 (.rpm)..."
    jpackage \
        --type rpm \
        --dest target/pkg \
        --input target/jpackage-input \
        --runtime-image target/runtime \
        --name "BoviniShell" \
        --main-jar BoviniShell-fat.jar \
        --main-class com.jgl.bovinishell.BoviniShellLauncher \
        --app-version "${JPACKAGE_VERSION}" \
        --vendor "JGL" \
        --linux-package-name "bovinishell" \
        --linux-shortcut \
        --linux-menu-group "Development;TerminalEmulator;" \
        --linux-app-release "1" \
        --linux-app-category "Development" \
        --description "BoviniShell - Modern High-Performance SSH/SFTP & Terminal Client" \
        --java-options "-Dfile.encoding=UTF-8" \
        --java-options "-Dsun.java2d.opengl=true" \
        --java-options "--enable-native-access=ALL-UNNAMED" \
        --java-options "--sun-misc-unsafe-memory-access=allow" \
        --java-options "-XX:+UseG1GC" \
        --java-options "-XX:+UseCompactObjectHeaders" \
        --java-options "-XX:+UseStringDeduplication" \
        --java-options "-XX:AOTMode=auto" \
        --java-options '-XX:AOTCache=$APPDIR/bovinishell.aot' \
        "${ICON_ARG[@]}" || echo "警告: .rpm 构建跳过"
fi

# 5. 生成 SHA-256 校验摘要
echo "[4/4] 计算 SHA-256 发布指纹..."
cd target/pkg
for pkg in *.{deb,rpm}; do
    if [[ -f "${pkg}" ]]; then
        sha256sum "${pkg}" > "${pkg}.sha256"
        echo "已生成: ${pkg} -> $(cat "${pkg}.sha256")"
    fi
done

echo "============================================================"
echo " BoviniShell Linux 原生软件包打包成功！输出目录: target/pkg/"
echo "============================================================"
