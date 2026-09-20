#!/bin/bash
# ==============================================================================
# BoviniShell macOS 极简分发包构建脚本 (依赖本机 JRE 模式)
# 输出: 轻量级 DMG/ZIP 安装包 (体积仅 ~15MB)
# ==============================================================================

set -e
cd "$(dirname "$0")/.."

echo "=== 1. 开始构建 Fat JAR ==="
./mvnw clean package -DskipTests

FAT_JAR="target/BoviniShell-1.0.0-fat.jar"
if [ ! -f "$FAT_JAR" ]; then
    echo "错误: 未找到 Fat JAR: $FAT_JAR"
    exit 1
fi

echo ""
echo "=== 2. 组装 macOS 原生应用包 (临时构建目录) ==="
DIST_DIR="target/dist/mac"
BUILD_TMP="target/app_build"
APP_DIR="$BUILD_TMP/BoviniShell.app"

rm -rf "$BUILD_TMP"
mkdir -p "$DIST_DIR"
mkdir -p "$APP_DIR/Contents/MacOS"
mkdir -p "$APP_DIR/Contents/Resources"

# 拷贝元数据和图标
cp packing/mac/Info.plist "$APP_DIR/Contents/"
cp src/main/resources/icon/app/bovinishell.icns "$APP_DIR/Contents/Resources/"

# 拷贝 Fat JAR
cp "$FAT_JAR" "$APP_DIR/Contents/Resources/"

# 拷贝启动引导脚本
cp packing/mac/launcher.sh "$APP_DIR/Contents/MacOS/BoviniShell"
chmod +x "$APP_DIR/Contents/MacOS/BoviniShell"

echo "  -> App 结构组装完成 (临时目录: $APP_DIR)"

echo ""
echo "=== 3. 生成分发压缩包 (ZIP & DMG) ==="
ROOT_DIR="$(pwd)"
ZIP_OUT="$ROOT_DIR/$DIST_DIR/BoviniShell-1.0.0-mac-arm64.zip"
rm -f "$ZIP_OUT"

# 生成 ZIP
(cd "$BUILD_TMP" && zip -r -q "$ZIP_OUT" "BoviniShell.app")
echo "  -> 生成 ZIP: $DIST_DIR/BoviniShell-1.0.0-mac-arm64.zip"

# 若在 macOS 环境下，使用 hdiutil 生成漂亮的 DMG 镜像
if command -v hdiutil >/dev/null 2>&1; then
    DMG_TMP="$BUILD_TMP/dmg_tmp"
    rm -rf "$DMG_TMP"
    mkdir -p "$DMG_TMP"
    cp -R "$APP_DIR" "$DMG_TMP/"
    ln -s /Applications "$DMG_TMP/Applications"

    DMG_OUT="$ROOT_DIR/$DIST_DIR/BoviniShell-1.0.0-mac-arm64.dmg"
    rm -f "$DMG_OUT"
    hdiutil create -volname "BoviniShell" -srcfolder "$DMG_TMP" -ov -format UDZO "$DMG_OUT" -quiet
    rm -rf "$DMG_TMP"
    echo "  -> 生成 DMG: $DIST_DIR/BoviniShell-1.0.0-mac-arm64.dmg"
fi

# 清理中间组装目录，确保 dist/mac 仅包含最终发布包 (ZIP & DMG)，不生成/保留裸 BoviniShell.app
rm -rf "$BUILD_TMP"

echo ""
echo "=================================================="
echo "🎉 macOS 极简应用分发包打包完成！"
echo "1. ZIP 分发包: $DIST_DIR/BoviniShell-1.0.0-mac-arm64.zip ($(du -sh "$DIST_DIR/BoviniShell-1.0.0-mac-arm64.zip" | cut -f1))"
if [ -f "$DIST_DIR/BoviniShell-1.0.0-mac-arm64.dmg" ]; then
    echo "2. DMG 安装镜像: $DIST_DIR/BoviniShell-1.0.0-mac-arm64.dmg ($(du -sh "$DIST_DIR/BoviniShell-1.0.0-mac-arm64.dmg" | cut -f1))"
fi
echo "=================================================="
