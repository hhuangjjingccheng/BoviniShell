#!/bin/bash
# 自动打包脚本 - 生成独立 .exe 应用（自包含 JRE）+ setup.exe 安装包
# 可在 Git Bash / WSL 中运行，通过 PowerShell 桥接

cd "$(dirname "$0")/.." || exit 1

echo "=== 1. 开始构建 Fat JAR ==="
powershell.exe -Command "./mvnw.cmd clean package -DskipTests"
if [ $? -ne 0 ]; then
    echo "Maven 构建失败！"
    exit 1
fi

echo ""
echo "=== 2. 使用 jpackage 构建独立应用 ==="

ICON_ARG=""
if [ -f "src/main/resources/icon/app/bovinishell.ico" ]; then
    ICON_ARG="--icon src/main/resources/icon/app/bovinishell.ico"
    echo "  使用图标"
else
    echo "  未找到 .ico 图标，使用默认图标"
fi

# 关键：不使用 --add-modules，让 jpackage 自动检测所需模块
# Fat JAR 已包含 JavaFX 及其原生库
powershell.exe -Command "
    if (Test-Path 'target\pkg') { Remove-Item -Recurse -Force 'target\pkg' }
    if (Test-Path 'target\runtime') { Remove-Item -Recurse -Force 'target\runtime' }
    New-Item -ItemType Directory -Force -Path 'target\pkg' | Out-Null

    if (Test-Path 'target\jpackage-input') { Remove-Item -Recurse -Force 'target\jpackage-input' }
    New-Item -ItemType Directory -Force -Path 'target\jpackage-input' | Out-Null
    \$fatJar = Get-ChildItem -Path 'target\BoviniShell-*-fat.jar' | Select-Object -First 1
    Copy-Item \$fatJar.FullName 'target\jpackage-input\BoviniShell-fat.jar'

    jlink --add-modules java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output target/runtime

    & 'target\runtime\bin\java.exe' '-XX:AOTCacheOutput=target/jpackage-input/bovinishell.aot' '-XX:+UseG1GC' '-XX:+UseCompactObjectHeaders' '-XX:+UseStringDeduplication' '--enable-native-access=ALL-UNNAMED' '--sun-misc-unsafe-memory-access=allow' '-Dfile.encoding=UTF-8' '-Djava.awt.headless=true' '-Dbovinishell.aot.train=true' '-jar' 'target/jpackage-input/BoviniShell-fat.jar'

    jpackage $ICON_ARG --type app-image --dest target/pkg --input target/jpackage-input --runtime-image target/runtime --name BoviniShell --main-jar BoviniShell-fat.jar --main-class com.jgl.bovinishell.BoviniShellLauncher --app-version 1.0.1 --vendor JGL --description 'BoviniShell - SSH/SFTP Terminal Client' --java-options '-Dfile.encoding=UTF-8' --java-options '--enable-native-access=ALL-UNNAMED' --java-options '--sun-misc-unsafe-memory-access=allow' --java-options '-XX:+UseG1GC' --java-options '-XX:+UseCompactObjectHeaders' --java-options '-XX:+UseStringDeduplication' --java-options '-XX:AOTMode=auto' --java-options '-XX:AOTCache=\$APPDIR/bovinishell.aot'

    if (-not (Test-Path 'target\pkg\BoviniShell\runtime\bin\jli.dll')) {
        Write-Host 'ERROR: runtime missing jli.dll'
        exit 1
    }
    if (-not (Test-Path 'target\pkg\BoviniShell\runtime\bin\server\jvm.dll')) {
        Write-Host 'ERROR: runtime missing jvm.dll'
        exit 1
    }
"
if [ $? -ne 0 ]; then
    echo "jpackage 打包失败！"
    exit 1
fi

echo ""
echo "=== 3. 使用 Inno Setup 生成 setup.exe（可选） ==="
ISCC=""
for p in "C:/Program Files (x86)/Inno Setup 6/ISCC.exe" "C:/Program Files/Inno Setup 6/ISCC.exe"; do
    if [ -f "$p" ]; then ISCC="$p"; break; fi
done

if [ -n "$ISCC" ]; then
    "$ISCC" "packing/setup.iss"
else
    echo "  提示: 安装 Inno Setup 后可生成 setup.exe"
    echo "  下载: https://jrsoftware.org/isdl.php"
fi

echo ""
echo "=== 打包完成！==="
echo "1. Fat JAR: target/BoviniShell-1.0.0-fat.jar"
echo "   java -jar target/BoviniShell-1.0.0-fat.jar"
echo ""
echo "2. 独立应用目录: target/pkg/BoviniShell/"
echo "   运行 target/pkg/BoviniShell/BoviniShell.exe，无需安装 Java"
if [ -f "target/pkg/BoviniShell-1.0.0-setup.exe" ]; then
    echo ""
    echo "3. 安装包: target/pkg/BoviniShell-1.0.0-setup.exe"
    echo "   双击安装，含桌面快捷方式和卸载程序"
fi
echo ""
