# ============================================================
# BoviniShell Windows 打包脚本 - 生成独立 .exe 应用（自包含 JDK 25 精简运行时 + Leyden AOT）
# 使用 JDK 25 LTS 内置的 jlink + jpackage 工具 + Inno Setup
# ============================================================
$ErrorActionPreference = "Stop"
# 自动检测 JAVA_HOME
if (-not $env:JAVA_HOME) {
    $jdkCandidates = @(
        "C:\Program Files\Java\jdk-25",
        "C:\Program Files\Eclipse Adoptium\jdk-25.0.0.36-hotspot",
        "C:\Program Files\Java\jdk-21"
    )
    foreach ($c in $jdkCandidates) {
        if (Test-Path "$c\bin\java.exe") {
            $env:JAVA_HOME = $c
            Write-Host "  检测到 JDK: $c" -ForegroundColor Gray
            break
        }
    }
    if (-not $env:JAVA_HOME) {
        Write-Host "错误: 未找到 JDK 25，请设置 JAVA_HOME 环境变量" -ForegroundColor Red
        Write-Host "  例如: `$env:JAVA_HOME='C:\Program Files\Java\jdk-25'" -ForegroundColor Yellow
        exit 1
    }
}
# 切换到项目根目录
Set-Location "$PSScriptRoot\.."
Write-Host "=== 1. 开始构建 Fat JAR ===" -ForegroundColor Cyan
.\mvnw.cmd clean package -DskipTests
if ($LASTEXITCODE -ne 0) {
    Write-Host "Maven 构建失败！" -ForegroundColor Red
    exit 1
}
# 验证 Fat JAR 是否生成
$fatJarItem = Get-ChildItem -Path "target\BoviniShell-*-fat.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $fatJarItem) {
    Write-Host "错误: 未找到 Fat JAR (target\BoviniShell-*-fat.jar)，请检查 maven-shade-plugin 配置" -ForegroundColor Red
    exit 1
}
$fatJarPath = $fatJarItem.FullName
$fatJarSize = [math]::Round($fatJarItem.Length / 1MB, 1)
Write-Host "  Fat JAR 已生成: $fatJarPath ($fatJarSize MB)" -ForegroundColor Green
Write-Host ""
Write-Host "=== 2. 使用 jlink + Leyden AOT + jpackage 构建独立应用（含 .exe + 精简 JRE） ===" -ForegroundColor Cyan
# 清理旧的打包目录
if (Test-Path "target\pkg") {
    Remove-Item -Recurse -Force "target\pkg"
}
if (Test-Path "target\runtime") {
    Remove-Item -Recurse -Force "target\runtime"
}
New-Item -ItemType Directory -Force -Path "target\pkg" | Out-Null
# 准备 jpackage 输入：固定命名为 BoviniShell-fat.jar 以对齐方案 B 热更新契约
if (Test-Path "target\jpackage-input") {
    Remove-Item -Recurse -Force "target\jpackage-input"
}
New-Item -ItemType Directory -Force -Path "target\jpackage-input" | Out-Null
Copy-Item $fatJarPath "target\jpackage-input\BoviniShell-fat.jar"

$appModules = "java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported"
& jlink --add-modules $appModules --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output "target/runtime"
if ($LASTEXITCODE -ne 0) {
    Write-Host "jlink 裁剪运行时失败！" -ForegroundColor Red
    exit 1
}

& "target/runtime/bin/java.exe" `
    "-XX:AOTCacheOutput=target/jpackage-input/bovinishell.aot" `
    "-XX:+UseG1GC" `
    "-XX:+UseCompactObjectHeaders" `
    "-XX:+UseStringDeduplication" `
    "--enable-native-access=ALL-UNNAMED" `
    "--sun-misc-unsafe-memory-access=allow" `
    "-Dfile.encoding=UTF-8" `
    "-Djava.awt.headless=true" `
    "-Dbovinishell.aot.train=true" `
    "-jar" "target/jpackage-input/BoviniShell-fat.jar"
if ($LASTEXITCODE -ne 0) {
    Write-Host "  警告: Windows Leyden AOT 预训练跳过" -ForegroundColor Yellow
    if (Test-Path "target/jpackage-input/bovinishell.aot") { Remove-Item -Force "target/jpackage-input/bovinishell.aot" }
}
# 图标
$iconPath = "src\main\resources\icon\app\bovinishell.ico"
$iconArg = @()
if (Test-Path $iconPath) {
    $iconArg = @("--icon", $iconPath)
    Write-Host "  使用图标: $iconPath" -ForegroundColor Green
} else {
    Write-Host "  警告: 未找到 .ico 图标文件，将使用默认图标" -ForegroundColor Yellow
    Write-Host "  提示: 可将 bovinishell.svg 转换为 .ico 格式" -ForegroundColor Gray
}
# jpackage 打包
jpackage @iconArg `
    --type app-image `
    --dest target/pkg `
    --input target/jpackage-input `
    --runtime-image target/runtime `
    --name "BoviniShell" `
    --main-jar BoviniShell-fat.jar `
    --main-class com.jgl.bovinishell.BoviniShellLauncher `
    --app-version 1.0.1 `
    --vendor "JGL" `
    --description "BoviniShell - SSH/SFTP Terminal Client" `
    --java-options "-Dfile.encoding=UTF-8" `
    --java-options "--enable-native-access=ALL-UNNAMED" `
    --java-options "--sun-misc-unsafe-memory-access=allow" `
    --java-options "-XX:+UseG1GC" `
    --java-options "-XX:+UseCompactObjectHeaders" `
    --java-options "-XX:+UseStringDeduplication" `
    --java-options "-XX:AOTMode=auto" `
    --java-options '-XX:AOTCache=$APPDIR/bovinishell.aot'
if ($LASTEXITCODE -ne 0) {
    Write-Host "jpackage 打包失败！" -ForegroundColor Red
    exit 1
}
# 验证运行时关键组件
# jpackage 默认使用 --strip-native-commands 移除 java.exe 是正常行为
# 启动器 BoviniShell.exe 直接通过 jli.dll 调用 JVM，不需要 java.exe
if (-not (Test-Path "target\pkg\BoviniShell\runtime\bin\jli.dll")) {
    Write-Host "错误: 运行时缺少 jli.dll，应用将无法启动" -ForegroundColor Red
    exit 1
}
if (-not (Test-Path "target\pkg\BoviniShell\runtime\bin\server\jvm.dll")) {
    Write-Host "错误: 运行时缺少 jvm.dll，应用将无法启动" -ForegroundColor Red
    exit 1
}
Write-Host "  运行时验证通过: jli.dll + jvm.dll 均存在" -ForegroundColor Green
# Inno Setup（可选）
$innoSetupPaths = @(
    "C:\Program Files (x86)\Inno Setup 6\ISCC.exe",
    "C:\Program Files\Inno Setup 6\ISCC.exe"
)
$iscc = $null
foreach ($p in $innoSetupPaths) {
    if (Test-Path $p) { $iscc = $p; break }
}
if ($iscc) {
    Write-Host ""
    Write-Host "=== 3. 使用 Inno Setup 生成 setup.exe 安装包 ===" -ForegroundColor Cyan
    & $iscc "packing\setup.iss"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Inno Setup 打包失败" -ForegroundColor Yellow
    }
} else {
    Write-Host ""
    Write-Host "提示: 安装 Inno Setup 后可生成 setup.exe 安装包" -ForegroundColor Yellow
    Write-Host "  下载: https://jrsoftware.org/isdl.php" -ForegroundColor Gray
}
Write-Host ""
Write-Host "=== 打包完成！===" -ForegroundColor Green
Write-Host ""
Write-Host "1. Fat JAR: target\BoviniShell-1.0.0-fat.jar" -ForegroundColor White
Write-Host "   java -jar target\BoviniShell-1.0.0-fat.jar" -ForegroundColor Gray
Write-Host ""
Write-Host "2. 独立应用目录: target\pkg\BoviniShell\" -ForegroundColor White
Write-Host "   运行 target\pkg\BoviniShell\BoviniShell.exe，无需安装 Java" -ForegroundColor Gray
if (Test-Path "target\pkg\BoviniShell-1.0.0-setup.exe") {
    Write-Host ""
    Write-Host "3. 安装包: target\pkg\BoviniShell-1.0.0-setup.exe" -ForegroundColor White
    Write-Host "   双击安装，含桌面快捷方式和卸载程序" -ForegroundColor Gray
}
Write-Host ""
