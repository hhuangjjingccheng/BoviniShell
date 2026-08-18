#!/bin/bash
# ==============================================================================
# BoviniShell Windows 极简分发包构建脚本 (依赖本机 JRE 模式)
# 输出: 轻量级 ZIP 压缩包及 Inno Setup 安装包 (体积仅 ~14MB)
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
echo "=== 2. 组装 Windows 分发目录 ==="
DIST_DIR="target/dist/win"
rm -rf "$DIST_DIR"
mkdir -p "$DIST_DIR"

cp "$FAT_JAR" "$DIST_DIR/"
cp packing/win/BoviniShell.bat "$DIST_DIR/"
cp packing/win/BoviniShell.vbs "$DIST_DIR/"
if [ -f "src/main/resources/icon/app/bovinishell.ico" ]; then
    cp src/main/resources/icon/app/bovinishell.ico "$DIST_DIR/"
fi

# 生成绿色版 ZIP
(cd "$DIST_DIR" && zip -q "BoviniShell-1.0.0-windows-x64.zip" BoviniShell-1.0.0-fat.jar BoviniShell.bat BoviniShell.vbs)

echo "  -> 生成绿色版 ZIP: $DIST_DIR/BoviniShell-1.0.0-windows-x64.zip"

echo ""
echo "=== 3. 检查 Inno Setup (可选生成 setup.exe) ==="
ISCC=""
for p in "C:/Program Files (x86)/Inno Setup 6/ISCC.exe" "C:/Program Files/Inno Setup 6/ISCC.exe"; do
    if [ -f "$p" ]; then ISCC="$p"; break; fi
done

if [ -n "$ISCC" ]; then
    "$ISCC" "packing/win/setup-local-jre.iss"
    echo "  -> 生成安装包: $DIST_DIR/BoviniShell-1.0.0-windows-x64-setup.exe"
else
    echo "  提示: 若安装了 Inno Setup，可运行 'iscc packing/win/setup-local-jre.iss' 生成单个安装包"
fi

echo ""
echo "=================================================="
echo "🎉 Windows 极简分发包打包完成！"
echo "1. 绿色版目录: $DIST_DIR/"
echo "2. ZIP 压缩包: $DIST_DIR/BoviniShell-1.0.0-windows-x64.zip"
echo "=================================================="
