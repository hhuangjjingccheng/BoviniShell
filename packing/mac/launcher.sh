#!/bin/bash
# ==============================================================================
# BoviniShell macOS 原生启动引导脚本 (依赖本机 JRE 模式)
# 针对 Apple Silicon (M1/M2/M3/M4) 及 Intel 架构自动检索并适配 Java 21+ 环境
# ==============================================================================

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
APP_ROOT="$( cd "$DIR/../.." && pwd )"
RESOURCES_DIR="$DIR/../Resources"

# 优先使用固定文件名 BoviniShell-fat.jar（支持客户端方案 B 热更新无缝覆盖），并兼容旧版带版本号文件名
resolve_jar_path() {
    local candidates=(
        "$RESOURCES_DIR/BoviniShell-fat.jar"
        "$DIR/BoviniShell-fat.jar"
        "$DIR/../../target/BoviniShell-fat.jar"
    )
    for c in "${candidates[@]}"; do
        if [ -f "$c" ]; then
            echo "$c"
            return 0
        fi
    done

    local glob_dirs=("$RESOURCES_DIR" "$DIR" "$DIR/../../target")
    for d in "${glob_dirs[@]}"; do
        if [ -d "$d" ]; then
            for f in "$d"/BoviniShell-*-fat.jar; do
                if [ -f "$f" ]; then
                    echo "$f"
                    return 0
                fi
            done
        fi
    done
    return 1
}

JAR_PATH="$(resolve_jar_path || true)"
if [ -z "$JAR_PATH" ] || [ ! -f "$JAR_PATH" ]; then
    osascript -e 'display dialog "未找到 BoviniShell 主程序包 (BoviniShell-fat.jar)，请重新下载安装。" with title "BoviniShell 启动失败" buttons {"确定"} default button 1 with icon stop' >/dev/null 2>&1 || true
    exit 1
fi

# 1. 检查给定 java 命令是否有效且版本 >= 21
is_valid_java21() {
    local j_bin="$1"
    if [ -x "$j_bin" ]; then
        local ver_output
        ver_output=$("$j_bin" -version 2>&1 | head -n 1)
        # 匹配版本号 (例如 "21.0.2" -> 21)
        local major_ver
        major_ver=$(echo "$ver_output" | sed -E 's/.*version "([0-9]+).*/\1/')
        if [ -n "$major_ver" ] && [ "$major_ver" -ge 21 ] 2>/dev/null; then
            return 0
        fi
    fi
    return 1
}

TARGET_JAVA=""

# 2. 读取用户在应用“系统设置”中配置的自定义 JAVA_HOME
CONFIG_FILE="$HOME/Library/Application Support/BoviniShell/app_config.json"
if [ ! -f "$CONFIG_FILE" ]; then
    CONFIG_FILE="$HOME/.bovinishell/app_config.json"
fi
if [ -f "$CONFIG_FILE" ]; then
    CUSTOM_HOME=$(grep -o '"javaHome"[[:space:]]*:[[:space:]]*"[^"]*"' "$CONFIG_FILE" | sed -E 's/.*"javaHome"[[:space:]]*:[[:space:]]*"([^"]*)".*/\1/')
    if [ -n "$CUSTOM_HOME" ]; then
        # 展开 ~ 路径
        CUSTOM_HOME="${CUSTOM_HOME/#\~/$HOME}"
        # 检查是否包含 Contents/Home
        if [ -d "$CUSTOM_HOME/Contents/Home" ]; then
            CUSTOM_HOME="$CUSTOM_HOME/Contents/Home"
        fi
        if is_valid_java21 "$CUSTOM_HOME/bin/java"; then
            TARGET_JAVA="$CUSTOM_HOME/bin/java"
        fi
    fi
fi

# 3. 若未指定或自定义路径无效，进行多路径自动探测
if [ -z "$TARGET_JAVA" ]; then
    # 3.1 检查系统环境变量 JAVA_HOME
    if [ -n "$JAVA_HOME" ] && is_valid_java21 "$JAVA_HOME/bin/java"; then
        TARGET_JAVA="$JAVA_HOME/bin/java"
    fi

    # 3.2 调用 macOS 标准 java_home 工具探测 Java 21+
    if [ -z "$TARGET_JAVA" ] && [ -x "/usr/libexec/java_home" ]; then
        DETECTED_HOME=$(/usr/libexec/java_home -v 21+ 2>/dev/null)
        if [ -n "$DETECTED_HOME" ] && is_valid_java21 "$DETECTED_HOME/bin/java"; then
            TARGET_JAVA="$DETECTED_HOME/bin/java"
        fi
    fi

    # 3.3 扫描 Homebrew (针对 Apple Silicon M系列优先 /opt/homebrew)
    if [ -z "$TARGET_JAVA" ]; then
        for hb_path in \
            "/opt/homebrew/opt/openjdk@21/bin/java" \
            "/opt/homebrew/opt/openjdk/bin/java" \
            "/usr/local/opt/openjdk@21/bin/java" \
            "/usr/local/opt/openjdk/bin/java"; do
            if is_valid_java21 "$hb_path"; then
                TARGET_JAVA="$hb_path"
                break
            fi
        done
    fi

    # 3.4 扫描 SDKMAN 候选版本
    if [ -z "$TARGET_JAVA" ] && [ -d "$HOME/.sdkman/candidates/java" ]; then
        for sdk_dir in "$HOME/.sdkman/candidates/java"/*; do
            if is_valid_java21 "$sdk_dir/bin/java"; then
                TARGET_JAVA="$sdk_dir/bin/java"
                break
            fi
        done
    fi

    # 3.5 扫描 macOS 系统 JVM 目录
    if [ -z "$TARGET_JAVA" ]; then
        for jvm_dir in /Library/Java/JavaVirtualMachines/*/Contents/Home; do
            if is_valid_java21 "$jvm_dir/bin/java"; then
                TARGET_JAVA="$jvm_dir/bin/java"
                break
            fi
        done
    fi

    # 3.6 回退至 PATH 中的 java
    if [ -z "$TARGET_JAVA" ]; then
        SYS_JAVA=$(which java 2>/dev/null)
        if [ -n "$SYS_JAVA" ] && is_valid_java21 "$SYS_JAVA"; then
            TARGET_JAVA="$SYS_JAVA"
        fi
    fi
fi

# 4. 结果处理
if [ -n "$TARGET_JAVA" ]; then
    # 启动应用，注入客户端专项目标调优参数（Serial GC、动态伸缩堆、紧凑线程栈）与 macOS 专属系统参数
    exec "$TARGET_JAVA" \
        -XX:+UseSerialGC \
        -Xms16m \
        -Xmx512m \
        -XX:MinHeapFreeRatio=15 \
        -XX:MaxHeapFreeRatio=40 \
        -XX:-ShrinkHeapInSteps \
        -XX:ReservedCodeCacheSize=48m \
        -Xss384k \
        -XX:CICompilerCount=2 \
        -Dsun.java2d.metal.cacheSize=16m \
        -Xdock:name="BoviniShell" \
        -Xdock:icon="$RESOURCES_DIR/bovinishell.icns" \
        -Dapple.laf.useScreenMenuBar=true \
        -Dapple.awt.application.name=BoviniShell \
        -jar "$JAR_PATH" "$@"
else
    # 弹出原生 GUI 提示框引导用户安装 Java 21
    CHOICE=$(osascript <<EOF
tell application "System Events"
    activate
    display dialog "BoviniShell 需要 Java 21 或更高版本的运行环境。\n\n当前系统中未检测到可用的 Java 21+（推荐 Eclipse Adoptium Temurin 21 或通过 Homebrew 安装 openjdk@21）。\n\n是否前往下载页面？" \
        with title "BoviniShell - 缺少 Java 21 运行环境" \
        buttons {"前往下载 Java 21", "退出"} \
        default button 1 \
        with icon stop
end tell
EOF
    )

    if echo "$CHOICE" | grep -q "前往下载"; then
        open "https://adoptium.net/temurin/releases/?version=21"
    fi
    exit 1
fi
