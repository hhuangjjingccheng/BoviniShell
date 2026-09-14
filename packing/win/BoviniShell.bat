@echo off
setlocal enabledelayedexpansion
title BoviniShell Launcher

set "DIR=%~dp0"
set "JAR_PATH=%DIR%BoviniShell-1.0.0-fat.jar"
if not exist "%JAR_PATH%" set "JAR_PATH=%DIR%..\..\target\BoviniShell-1.0.0-fat.jar"

set "TARGET_JAVA="

:: 1. 检查 javaHome
set "CONFIG_FILE=%APPDATA%\BoviniShell\app_config.json"
if not exist "%CONFIG_FILE%" set "CONFIG_FILE=%USERPROFILE%\.bovinishell\app_config.json"
if exist "%CONFIG_FILE%" (
    for /f "tokens=2 delims=:, " %%a in ('findstr /i "javaHome" "%CONFIG_FILE%" 2^>nul') do (
        set "CUST_PATH=%%~a"
        set "CUST_PATH=!CUST_PATH:"=!"
        if exist "!CUST_PATH!\bin\javaw.exe" set "TARGET_JAVA=!CUST_PATH!\bin\javaw.exe"
        if exist "!CUST_PATH!\bin\java.exe" if not defined TARGET_JAVA set "TARGET_JAVA=!CUST_PATH!\bin\java.exe"
    )
)

:: 2. 检查 JAVA_HOME
if not defined TARGET_JAVA (
    if defined JAVA_HOME (
        if exist "%JAVA_HOME%\bin\javaw.exe" set "TARGET_JAVA=%JAVA_HOME%\bin\javaw.exe"
        if exist "%JAVA_HOME%\bin\java.exe" if not defined TARGET_JAVA set "TARGET_JAVA=%JAVA_HOME%\bin\java.exe"
    )
)

:: 3. 常见 Windows 安装路径扫描 (Java 21+)
if not defined TARGET_JAVA (
    for /d %%d in ("C:\Program Files\Eclipse Adoptium\jdk-21*" "C:\Program Files\Java\jdk-21*" "C:\Program Files\Microsoft\jdk-21*" "C:\Program Files\Amazon Corretto\jdk-21*" "C:\Program Files\Zulu\zulu-21*") do (
        if exist "%%~fd\bin\javaw.exe" (
            set "TARGET_JAVA=%%~fd\bin\javaw.exe"
            goto :found
        )
    )
)

:: 4. PATH 中的 javaw.exe
if not defined TARGET_JAVA (
    for /f "delims=" %%i in ('where javaw.exe 2^>nul') do (
        set "TARGET_JAVA=%%i"
        goto :found
    )
)

:found
if defined TARGET_JAVA (
    start "" "%TARGET_JAVA%" -XX:+UseSerialGC -Xms24m -Xmx256m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=40 -XX:-ShrinkHeapInSteps -Xss384k -XX:CICompilerCount=2 -jar "%JAR_PATH%" %*
) else (
    echo =======================================================
    echo [错误] 未在系统中检测到 Java 21+ 运行环境！
    echo 请安装 Java 21 (推荐 Eclipse Adoptium Temurin 21)
    echo 下载地址: https://adoptium.net/temurin/releases/?version=21
    echo =======================================================
    pause
)
