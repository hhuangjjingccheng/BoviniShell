#!/usr/bin/env bash
# ==============================================================================
# BoviniShell macOS 极简分发包构建脚本 (不含内置 JRE，依赖本机 Java 21+ 运行环境)
# 用法:
#   ./packing/build-mac-local-jre.sh [版本号] [--skip-build]
# 输出:
#   target/dist/mac/BoviniShell-<ver>-mac-local-jre.dmg (+ .sha256)
#   target/dist/mac/BoviniShell-<ver>-mac-local-jre.zip (+ .sha256)
# ==============================================================================
set -euo pipefail

cd "$(dirname "$0")/.."

APP_VERSION=""
SKIP_BUILD=false

for arg in "$@"; do
    case "$arg" in
        --skip-build)
            SKIP_BUILD=true
            ;;
        -*)
            echo "错误: 未知参数: $arg" >&2
            exit 1
            ;;
        *)
            if [ -z "$APP_VERSION" ]; then
                APP_VERSION="${arg#v}"
            fi
            ;;
    esac
done

chmod +x ./mvnw
if [ -z "$APP_VERSION" ]; then
    APP_VERSION=$(./mvnw help:evaluate -Dexpression=project.version -q -DforceStdout)
fi

# 规范化 macOS Info.plist 所需的纯数字版本号 (X.Y.Z)
PLIST_VERSION=$(echo "${APP_VERSION}" | sed -E 's/-.*$//' | sed -E 's/^0\./1./')
if [[ ! "${PLIST_VERSION}" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
    PLIST_VERSION="1.0.0"
fi

echo "============================================================"
echo " 正在构建 BoviniShell macOS 不含 JRE 极简包: ${APP_VERSION} (BundleVersion: ${PLIST_VERSION})"
echo "============================================================"

if [ "$SKIP_BUILD" = false ]; then
    echo "=== 1. 开始构建 Fat JAR ==="
    ./mvnw clean package -DskipTests -B
else
    echo "=== 1. 已指定 --skip-build，复用已有 Fat JAR ==="
fi

FAT_JAR="target/BoviniShell-${APP_VERSION}-fat.jar"
if [ ! -f "$FAT_JAR" ]; then
    FAT_JAR=$(ls target/BoviniShell-*-fat.jar 2>/dev/null | head -n 1 || true)
fi
if [ -z "$FAT_JAR" ] || [ ! -f "$FAT_JAR" ]; then
    echo "错误: 未找到 Fat JAR (期望: target/BoviniShell-${APP_VERSION}-fat.jar)" >&2
    exit 1
fi

echo ""
echo "=== 2. 组装 macOS 原生应用包 (不含 JRE，固定主包名 BoviniShell-fat.jar) ==="
DIST_DIR="target/dist/mac"
BUILD_TMP="target/app_build_local_jre"
APP_DIR="$BUILD_TMP/BoviniShell.app"

rm -rf "$BUILD_TMP"
mkdir -p "$DIST_DIR"
mkdir -p "$APP_DIR/Contents/MacOS"
mkdir -p "$APP_DIR/Contents/Resources"

# 拷贝 Info.plist 并动态写入当前版本号（不污染源码目录文件）
cp packing/mac/Info.plist "$APP_DIR/Contents/Info.plist"
sed -i.bak \
    -e "/<key>CFBundleShortVersionString<\/key>/{n;s/<string>[^<]*<\/string>/<string>${PLIST_VERSION}<\/string>/;}" \
    -e "/<key>CFBundleVersion<\/key>/{n;s/<string>[^<]*<\/string>/<string>${PLIST_VERSION}<\/string>/;}" \
    "$APP_DIR/Contents/Info.plist"
rm -f "$APP_DIR/Contents/Info.plist.bak"

cp src/main/resources/icon/app/bovinishell.icns "$APP_DIR/Contents/Resources/"

# 固定名称 BoviniShell-fat.jar，确保方案 B 热更新可直接覆写并平滑重启
cp "$FAT_JAR" "$APP_DIR/Contents/Resources/BoviniShell-fat.jar"

# 拷贝启动引导脚本
cp packing/mac/launcher.sh "$APP_DIR/Contents/MacOS/BoviniShell"
chmod +x "$APP_DIR/Contents/MacOS/BoviniShell"

echo "  -> App 结构组装完成 (主包: $APP_DIR/Contents/Resources/BoviniShell-fat.jar)"

echo ""
echo "=== 3. 生成分发包 (ZIP & DMG) 与 SHA-256 校验摘要 ==="
ROOT_DIR="$(pwd)"
BASE_NAME="BoviniShell-${APP_VERSION}-mac-local-jre"
ZIP_OUT="$ROOT_DIR/$DIST_DIR/${BASE_NAME}.zip"
rm -f "$ZIP_OUT" "${ZIP_OUT}.sha256"

# 生成 ZIP
(cd "$BUILD_TMP" && zip -r -q "$ZIP_OUT" "BoviniShell.app")
shasum -a 256 "$ZIP_OUT" | awk -v fn="${BASE_NAME}.zip" '{print $1 "  " fn}' > "${ZIP_OUT}.sha256"
echo "  -> 生成 ZIP: $DIST_DIR/${BASE_NAME}.zip"

# 若在 macOS 环境下，使用 hdiutil 生成轻量 DMG 镜像
DMG_OUT="$ROOT_DIR/$DIST_DIR/${BASE_NAME}.dmg"
if command -v hdiutil >/dev/null 2>&1; then
    DMG_TMP="$BUILD_TMP/dmg_tmp"
    rm -rf "$DMG_TMP"
    mkdir -p "$DMG_TMP"
    cp -R "$APP_DIR" "$DMG_TMP/"
    ln -s /Applications "$DMG_TMP/Applications"

    rm -f "$DMG_OUT" "${DMG_OUT}.sha256"
    hdiutil create -volname "BoviniShell" -srcfolder "$DMG_TMP" -ov -format UDZO "$DMG_OUT" -quiet
    shasum -a 256 "$DMG_OUT" | awk -v fn="${BASE_NAME}.dmg" '{print $1 "  " fn}' > "${DMG_OUT}.sha256"
    rm -rf "$DMG_TMP"
    echo "  -> 生成 DMG: $DIST_DIR/${BASE_NAME}.dmg"
fi

# 清理中间组装目录，确保 dist/mac 仅包含最终发布包
rm -rf "$BUILD_TMP"

echo ""
echo "============================================================"
echo "🎉 macOS 不含 JRE 极简分发包构建完成！"
echo "1. ZIP 分发包 : $DIST_DIR/${BASE_NAME}.zip ($(du -sh "$ZIP_OUT" | cut -f1))"
if [ -f "$DMG_OUT" ]; then
    echo "2. DMG 安装镜像: $DIST_DIR/${BASE_NAME}.dmg ($(du -sh "$DMG_OUT" | cut -f1))"
fi
echo "============================================================"
