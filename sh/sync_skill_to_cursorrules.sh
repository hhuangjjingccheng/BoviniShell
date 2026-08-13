#!/bin/bash

# 获取项目根目录 (BoviniShell/sh 的上一级的上一级)
PROJECT_ROOT=$(cd "$(dirname "$0")/../.." && pwd)

SKILL_FILE="$PROJECT_ROOT/BoviniShell/skills/SKILL.md"
TARGET_FILE="$PROJECT_ROOT/.cursorrules"

if [ ! -f "$SKILL_FILE" ]; then
    echo "错误：找不到 $SKILL_FILE"
    exit 1
fi

echo "=================================================="
echo "👀 开始监听 SKILL.md 的修改..."
echo "📄 源文件: $SKILL_FILE"
echo "🎯 目标文件: $TARGET_FILE"
echo "💡 提示：请保持此脚本在后台运行 (Ctrl+C 退出)"
echo "=================================================="

# 获取初始修改时间 (兼容 macOS stat -f %m 和 Linux stat -c %Y)
if stat -f "%m" "$SKILL_FILE" >/dev/null 2>&1; then
    # macOS
    GET_MOD_TIME='stat -f "%m" "$SKILL_FILE"'
else
    # Linux
    GET_MOD_TIME='stat -c "%Y" "$SKILL_FILE"'
fi

LAST_MOD=$(eval $GET_MOD_TIME)

# 强制先同步一次，确保最新
cp "$SKILL_FILE" "$TARGET_FILE"
echo "[$(date '+%Y-%m-%d %H:%M:%S')] 🚀 已执行初次全量同步！"

while true; do
    sleep 2
    CURRENT_MOD=$(eval $GET_MOD_TIME)
    
    if [ "$CURRENT_MOD" != "$LAST_MOD" ]; then
        echo "[$(date '+%Y-%m-%d %H:%M:%S')] 🔄 检测到 SKILL.md 改动，正在同步到 .cursorrules..."
        cp "$SKILL_FILE" "$TARGET_FILE"
        LAST_MOD=$CURRENT_MOD
        echo "[$(date '+%Y-%m-%d %H:%M:%S')] ✅ 同步完成！"
    fi
done
