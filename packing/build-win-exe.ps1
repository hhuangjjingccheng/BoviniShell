# ============================================================
# BoviniShell Windows 打包脚本 - 生成独立 .exe 应用（自包含 JRE）
# 使用 JDK 21 内置的 jpackage 工具 + Inno Setup
# ============================================================

$ErrorActionPreference = "Stop"

# 自动检测 JAVA_HOME
if (-not $env:JAVA_HOME) {
    $jdkCandidates = @(
        "C:\Program Files\Java\jdk-21",
        "C:\Program Files\Java\jdk-21.0.7",
        "C:\Program Files\Eclipse Adoptium\jdk-21.0.7.7-hotspot"
    )
    foreach ($c in $jdkCandidates) {
        if (Test-Path "$c\bin\java.exe") {
            $env:JAVA_HOME = $c
            Write-Host "  检测到 JDK: $c" -ForegroundColor Gray
            break
        }
    }
    if (-not $env:JAVA_HOME) {
        Write-Host "错误: 未找到 JDK，请设置 JAVA_HOME 环境变量" -ForegroundColor Red
        Write-Host "  例如: `$env:JAVA_HOME='C:\Program Files\Java\jdk-21'" -ForegroundColor Yellow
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
$fatJarPath = "target\BoviniShell-1.0.0-fat.jar"
if (-not (Test-Path $fatJarPath)) {
    Write-Host "错误: 未找到 Fat JAR ($fatJarPath)，请检查 maven-shade-plugin 配置" -ForegroundColor Red
    exit 1
}
$fatJarSize = [math]::Round((Get-Item $fatJarPath).Length / 1MB, 1)
Write-Host "  Fat JAR 已生成: $fatJarPath ($fatJarSize MB)" -ForegroundColor Green

Write-Host ""
Write-Host "=== 2. 使用 jpackage 构建独立应用（含 .exe + 精简 JRE） ===" -ForegroundColor Cyan

# 清理旧的打包目录
if (Test-Path "target\pkg") {
    Remove-Item -Recurse -Force "target\pkg"
}
New-Item -ItemType Directory -Force -Path "target\pkg" | Out-Null

# 准备 jpackage 输入：只放 Fat JAR（已包含所有依赖含 JavaFX 原生库）
if (Test-Path "target\jpackage-input") {
    Remove-Item -Recurse -Force "target\jpackage-input"
}
New-Item -ItemType Directory -Force -Path "target\jpackage-input" | Out-Null
Copy-Item $fatJarPath "target\jpackage-input\"

# 复制 BouncyCastle JAR 作为独立签名 JAR（shade 插件已将其从 Fat JAR 中排除）
# JCE 验证 Provider 时需要完整的 JAR 签名，不能合入 Fat JAR
Write-Host "  复制 BouncyCastle 签名 JAR..." -ForegroundColor Gray
.\mvnw.cmd dependency:copy-dependencies "-DincludeArtifactIds=bcprov-jdk18on,bcpkix-jdk18on" -DoutputDirectory=target/jpackage-input -q
if ($LASTEXITCODE -ne 0) {
    Write-Host "警告: 复制 BouncyCastle JAR 失败" -ForegroundColor Yellow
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
# 关键：不使用 --add-modules 限制，让 jpackage 通过 jdeps 自动检测所需 JDK 模块
# Fat JAR 已包含 JavaFX 及其所有原生库，运行时从 JAR 中提取加载
jpackage @iconArg `
    --type app-image `
    --dest target/pkg `
    --input target/jpackage-input `
    --name "BoviniShell" `
    --main-jar BoviniShell-1.0.0-fat.jar `
    --main-class com.jgl.bovinishell.Launcher `
    --app-version 1.0.0 `
    --vendor "JGL" `
    --description "BoviniShell - SSH/SFTP Terminal Client"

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
