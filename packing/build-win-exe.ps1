# ============================================================
# FXShell Windows 打包脚本 - 生成独立 .exe 应用（自包含 JRE）
# 使用 JDK 21 内置的 jpackage 工具 + Inno Setup
# ============================================================

$ErrorActionPreference = "Stop"

# 切换到项目根目录
Set-Location "$PSScriptRoot\.."

Write-Host "=== 1. 开始构建项目并收集依赖 JAR 包 ===" -ForegroundColor Cyan
.\mvnw.cmd clean package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/jpackage-input -DskipTests
if ($LASTEXITCODE -ne 0) {
    Write-Host "Maven 构建失败！" -ForegroundColor Red
    exit 1
}

Write-Host ""
Write-Host "=== 2. 使用 jpackage 构建独立应用（含 .exe + 精简 JRE） ===" -ForegroundColor Cyan

if (Test-Path "target\pkg") {
    Remove-Item -Recurse -Force "target\pkg"
}
New-Item -ItemType Directory -Force -Path "target\pkg" | Out-Null

if (Test-Path "target\jpackage-input\FXShell-1.0.0-fat.jar") {
    Remove-Item -Force "target\jpackage-input\FXShell-1.0.0-fat.jar"
}
Copy-Item "target\FXShell-1.0.0.jar" "target\jpackage-input\"

$iconPath = "src\main\resources\icon\app\fxshell.ico"
$iconArg = @()
if (Test-Path $iconPath) {
    $iconArg = @("--icon", $iconPath)
    Write-Host "  使用图标: $iconPath" -ForegroundColor Green
} else {
    Write-Host "  警告: 未找到 .ico 图标文件 ($iconPath)，将使用默认图标" -ForegroundColor Yellow
    Write-Host "  提示: 可将 fxshell.svg 转换为 .ico 格式 (推荐使用 ImageMagick 或在线工具)" -ForegroundColor Yellow
}

jpackage @iconArg `
    --type app-image `
    --dest target/pkg `
    --input target/jpackage-input `
    --name "FXShell" `
    --main-jar FXShell-1.0.0.jar `
    --main-class com.jgl.fxshell.Launcher `
    --add-modules java.base,java.sql,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata `
    --app-version 1.0.0 `
    --vendor "JGL" `
    --description "FXShell - SSH/SFTP Terminal Client"

if ($LASTEXITCODE -ne 0) {
    Write-Host "jpackage 打包失败！" -ForegroundColor Red
    exit 1
}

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
        Write-Host "Inno Setup 打包失败，请检查 setup.iss 配置" -ForegroundColor Yellow
    }
} else {
    Write-Host ""
    Write-Host "=== 提示: 安装 Inno Setup 后可生成单个 setup.exe 安装包 ===" -ForegroundColor Yellow
    Write-Host "  下载地址: https://jrsoftware.org/isdl.php" -ForegroundColor Gray
    Write-Host "  安装后重新运行此脚本即可自动生成 setup.exe" -ForegroundColor Gray
}

Write-Host ""
Write-Host "=== 打包完成！===" -ForegroundColor Green
Write-Host ""
Write-Host "1. 独立可执行 JAR 包位置: target\FXShell-1.0.0-fat.jar" -ForegroundColor White
Write-Host "   可直接通过命令运行: java -jar target\FXShell-1.0.0-fat.jar" -ForegroundColor Gray
Write-Host ""
Write-Host "2. Windows 独立应用目录: target\pkg\FXShell\" -ForegroundColor White
Write-Host "   内含 FXShell.exe 启动器 + 精简 JRE 运行时" -ForegroundColor Gray
Write-Host "   可直接运行 target\pkg\FXShell\FXShell.exe" -ForegroundColor Gray
Write-Host "   或压缩整个 FXShell 目录后分发给其他用户" -ForegroundColor Gray
if (Test-Path "target\pkg\FXShell-1.0.0-setup.exe") {
    Write-Host ""
    Write-Host "3. 安装包: target\pkg\FXShell-1.0.0-setup.exe" -ForegroundColor White
    Write-Host "   单个 .exe 安装程序，含安装向导、桌面快捷方式和卸载程序" -ForegroundColor Gray
}
Write-Host ""