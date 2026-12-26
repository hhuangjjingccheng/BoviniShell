# ==============================================================================
# BoviniShell Windows MSIX / Microsoft Store 现代化应用包转换构建脚本
# ==============================================================================
param(
    [string]$AppVersion = "1.0.0",
    [string]$CertificatePath = "",
    [string]$CertificatePassword = ""
)

$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $RootDir

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " 正在构建 BoviniShell Windows MSIX 现代化商店分发包: $AppVersion" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

# 1. 规范化四位版本号 (X.Y.Z.0)
$VersionParts = $AppVersion.Split("-")[0].Split(".")
while ($VersionParts.Count -lt 3) { $VersionParts += "0" }
$MsixVersion = "$($VersionParts[0]).$($VersionParts[1]).$($VersionParts[2]).0"

# 2. 确保 jpackage 绿色解压目录 (app-image) 已生成
$AppImageDir = "target/BoviniShell"
if (-not (Test-Path $AppImageDir)) {
    Write-Host "[1/3] 生成 jlink + Leyden AOT + jpackage app-image 绿色运行时..." -ForegroundColor Yellow
    $AppModules = "java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported"
    if (Test-Path "target/runtime") { Remove-Item -Recurse -Force "target/runtime" }
    & jlink --add-modules $AppModules --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output "target/runtime"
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
        if (Test-Path "target/jpackage-input/bovinishell.aot") { Remove-Item -Force "target/jpackage-input/bovinishell.aot" }
    }
    $JPackageArgs = @(
        "--type", "app-image",
        "--dest", "target",
        "--input", "target/jpackage-input",
        "--runtime-image", "target/runtime",
        "--name", "BoviniShell",
        "--main-jar", "BoviniShell-fat.jar",
        "--main-class", "com.jgl.bovinishell.BoviniShellLauncher",
        "--java-options", "-Dfile.encoding=UTF-8",
        "--java-options", "--enable-native-access=ALL-UNNAMED",
        "--java-options", "--sun-misc-unsafe-memory-access=allow",
        "--java-options", "-XX:+UseG1GC",
        "--java-options", "-XX:+UseCompactObjectHeaders",
        "--java-options", "-XX:+UseStringDeduplication",
        "--java-options", "-XX:AOTMode=auto",
        "--java-options", '-XX:AOTCache=$APPDIR/bovinishell.aot'
    )
    if (Test-Path "src/main/resources/icon/app/bovinishell.ico") {
        $JPackageArgs += "--icon"
        $JPackageArgs += "src/main/resources/icon/app/bovinishell.ico"
    }
    & jpackage @JPackageArgs
}

# 3. 准备 MSIX 打包暂存目录
Write-Host "[2/3] 组装 MSIX 清单与视觉资源..." -ForegroundColor Yellow
$MsixLayoutDir = "target/msix-layout"
if (Test-Path $MsixLayoutDir) { Remove-Item -Recurse -Force $MsixLayoutDir }
New-Item -ItemType Directory -Path "$MsixLayoutDir/app" | Out-Null
New-Item -ItemType Directory -Path "$MsixLayoutDir/Assets" | Out-Null

Copy-Item -Recurse -Force "$AppImageDir/*" "$MsixLayoutDir/app/"

# 注入动态版本号至 AppxManifest.xml
$ManifestContent = Get-Content "packing/win/AppxManifest.xml" -Raw
$ManifestContent = $ManifestContent -replace 'Version="1.0.0.0"', "Version=`"$MsixVersion`""
Set-Content -Path "$MsixLayoutDir/AppxManifest.xml" -Value $ManifestContent

# 拷贝默认应用徽标资产
if (Test-Path "src/main/resources/icon/app/bovinishell.png") {
    Copy-Item "src/main/resources/icon/app/bovinishell.png" "$MsixLayoutDir/Assets/StoreLogo.png"
    Copy-Item "src/main/resources/icon/app/bovinishell.png" "$MsixLayoutDir/Assets/Square150x150Logo.png"
    Copy-Item "src/main/resources/icon/app/bovinishell.png" "$MsixLayoutDir/Assets/Square44x44Logo.png"
    Copy-Item "src/main/resources/icon/app/bovinishell.png" "$MsixLayoutDir/Assets/Wide310x150Logo.png"
}

# 4. 调用 Windows SDK MakeAppx.exe 进行打包
Write-Host "[3/3] 打包生成 MSIX 容器..." -ForegroundColor Yellow
New-Item -ItemType Directory -Force -Path "target/pkg" | Out-Null
$OutputFile = "$RootDir/target/pkg/BoviniShell-$AppVersion.msix"

$MakeAppxPath = "makeappx.exe"
# 自动定位 Windows 10/11 SDK 安装路径
$SdkDirs = Get-ChildItem "C:\Program Files (x86)\Windows Kits\10\bin\10.*" -ErrorAction SilentlyContinue | Sort-Object Name -Descending
if ($SdkDirs) {
    $SdkBin = Join-Path $SdkDirs[0].FullName "x64\makeappx.exe"
    if (Test-Path $SdkBin) { $MakeAppxPath = $SdkBin }
}

& $MakeAppxPath pack /d "$MsixLayoutDir" /p "$OutputFile" /o

# 5. 代码签名（若提供了签名证书）
if ($CertificatePath -and (Test-Path $CertificatePath)) {
    Write-Host "正在对 MSIX 包执行数字签名..." -ForegroundColor Cyan
    $SignToolPath = "signtool.exe"
    if ($SdkDirs) {
        $SignBin = Join-Path $SdkDirs[0].FullName "x64\signtool.exe"
        if (Test-Path $SignBin) { $SignToolPath = $SignBin }
    }
    $SignArgs = @("sign", "/fd", "SHA256", "/a", "/f", $CertificatePath)
    if ($CertificatePassword) {
        $SignArgs += @("/p", $CertificatePassword)
    }
    $SignArgs += $OutputFile
    & $SignToolPath @SignArgs
}

# 6. 计算 SHA-256 摘要
$Hash = (Get-FileHash -Path $OutputFile -Algorithm SHA256).Hash.ToLower()
Set-Content -Path "$OutputFile.sha256" -Value "$Hash  $(Split-Path $OutputFile -Leaf)" -NoNewline

Write-Host "============================================================" -ForegroundColor Green
Write-Host " MSIX 包已成功输出: $OutputFile" -ForegroundColor Green
Write-Host " SHA-256: $Hash" -ForegroundColor Green
Write-Host "============================================================" -ForegroundColor Green
