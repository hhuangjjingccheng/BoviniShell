#!/bin/bash
# 自动打包脚本 - 生成可执行的 Fat JAR 和 Windows 原生 .exe 安装包
# 可在 Git Bash / WSL 中运行
# 通过 PowerShell 桥接调用 Windows 原生的 mvnw.cmd 和 jpackage

# 切换到项目根目录，以便脚本可以在任何地方运行
cd "$(dirname "$0")/.." || exit 1

echo "=== 1. 开始构建项目并收集依赖 JAR 包 ==="
powershell.exe -Command "./mvnw.cmd clean package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/jpackage-input -DskipTests"
if [ $? -ne 0 ]; then
    echo "Maven 构建失败！"
    exit 1
fi

echo ""
echo "=== 2. 使用 jpackage 构建 Windows 原生 .exe 安装包 ==="

# 检查图标文件
ICON_ARG=""
if [ -f "src/main/resources/icon/app/fxshell.ico" ]; then
    ICON_ARG="--icon src/main/resources/icon/app/fxshell.ico"
    echo "  使用图标: src/main/resources/icon/app/fxshell.ico"
else
    echo "  警告: 未找到 .ico 图标文件，将使用默认图标"
    echo "  提示: 可将 fxshell.svg 转换为 .ico 格式 (推荐使用 ImageMagick 或在线工具)"
fi

# 运行 jpackage 生成独立应用目录（含 .exe 启动器 + 精简 JRE）
powershell.exe -Command "
    if (Test-Path 'target\pkg') { Remove-Item -Recurse -Force 'target\pkg' }
    New-Item -ItemType Directory -Force -Path 'target\pkg' | Out-Null

    if (Test-Path 'target\jpackage-input\FXShell-1.0.0-fat.jar') { Remove-Item -Force 'target\jpackage-input\FXShell-1.0.0-fat.jar' }
    Copy-Item 'target\FXShell-1.0.0.jar' 'target\jpackage-input\'

    jpackage $ICON_ARG --type app-image --dest target/pkg --input target/jpackage-input --name FXShell --main-jar FXShell-1.0.0.jar --main-class com.jgl.fxshell.Launcher --add-modules java.base,java.sql,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata --app-version 1.0.0 --vendor JGL --description 'FXShell - SSH/SFTP Terminal Client'
"

if [ $? -ne 0 ]; then
    echo "jpackage 打包失败！"
    exit 1
fi

echo ""
echo "=== 3. 尝试使用 Inno Setup 生成 setup.exe 安装包（可选） ==="
# 检测 Inno Setup 是否安装
ISCC=""
for p in "C:/Program Files (x86)/Inno Setup 6/ISCC.exe" "C:/Program Files/Inno Setup 6/ISCC.exe"; do
    if [ -f "$p" ]; then
        ISCC="$p"
        break
    fi
done

if [ -n "$ISCC" ]; then
    "$ISCC" "packing/setup.iss"
    if [ $? -ne 0 ]; then
        echo "Inno Setup 打包失败，请检查 setup.iss 配置"
    fi
else
    echo "  提示: 安装 Inno Setup 后可生成单个 setup.exe 安装包"
    echo "  下载地址: https://jrsoftware.org/isdl.php"
    echo "  安装后重新运行此脚本即可自动生成 setup.exe"
fi

echo ""
echo "=== 打包完成！==="
echo "1. 独立可执行 JAR 包位置: target/FXShell-1.0.0-fat.jar"
echo "   您可以直接通过命令运行它: java -jar target/FXShell-1.0.0-fat.jar"
echo ""
echo "2. Windows 独立应用目录: target/pkg/FXShell/"
echo "   内含 FXShell.exe 启动器 + 精简 JRE 运行时"
echo "   可直接运行 target/pkg/FXShell/FXShell.exe，或压缩整个 FXShell 目录分发"
if [ -f "target/pkg/FXShell-1.0.0-setup.exe" ]; then
    echo ""
    echo "3. 安装包: target/pkg/FXShell-1.0.0-setup.exe"
    echo "   单个 .exe 安装程序，含安装向导、桌面快捷方式和卸载程序"
fi
echo ""
