#!/bin/bash
# ==============================================================================
# i18n 多语言常量自动化生成脚本 (Plan C: 强类型安全方案)
# ==============================================================================
#
# 【具体用法场景演示】
# 假设你想在界面上加一个叫做“高级设置”的新按钮：
#
# 1. 你在 messages.properties 里写下一行：
#    button.advanced.settings=高级设置
#
# 2. 重点来了：你双击（或在终端里）运行一下这个脚本：
#    sh sh/generate_i18n_keys.sh
#    (它会像一个机器人一样，把文件里所有的词条扫一遍，然后在 I18nKeys.java 里自动生成一行：)
#    String BUTTON_ADVANCED_SETTINGS = "button.advanced.settings";
#
# 3. 然后你去 Java 代码里写：
#    button.setText(I18nUtils.getString(I18nKeys.BUTTON_ADVANCED_SETTINGS));
#
# 【爽点与优势】：
# - 当你打出 I18nKeys. 的时候，IDEA 会自动弹出补全提示，你直接按回车就行，不用再拼写单词了。
# - 如果你乱写一个 I18nKeys.BUUTON_ADVANCED，IDEA 会直接标红报错，根本不让你启动程序。
# ==============================================================================
# 获取相对本脚本的安全绝对路径
DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
PROPERTIES_FILE="$DIR/../src/main/resources/messages.properties"
OUTPUT_FILE="$DIR/../src/main/java/com/jgl/bovinishell/config/I18nKeys.java"
TMP_FILE="${OUTPUT_FILE}.tmp"

{
    echo "package com.jgl.bovinishell.config;"
    echo ""
    echo "/**"
    echo " * 全局多语言国际化键值常量接口 (I18nKeys)"
    echo " * <p>"
    echo " * 基于 messages.properties 自动同步生成（保留既有历史常量命名映射，新增词条自动转为 UPPER_SNAKE_CASE）。"
    echo " * 请勿手工增删常量；如有新增/删除词条，请运行 sh sh/generate_i18n_keys.sh 重新生成。"
    echo " */"
    echo "public interface I18nKeys {"
} > "$TMP_FILE"

# 第一遍扫描既有 I18nKeys.java 保留历史自定义常量名（如 CMDEDITOR_* / KEYMANAGER_*），
# 第二遍扫描 messages.properties 为所有词条输出 1:1 强类型常量（自动剔除已废弃死键）
awk '
FNR == NR {
    if (match($0, /String[ \t]+[A-Z0-9_]+[ \t]*=[ \t]*"[^"]+"/)) {
        stmt = substr($0, RSTART, RLENGTH);
        const_name = stmt;
        sub(/^String[ \t]+/, "", const_name);
        sub(/[ \t]*=.*$/, "", const_name);
        val = stmt;
        sub(/^[^"]*"/, "", val);
        sub(/"$/, "", val);
        if (val != "" && const_name != "") {
            existing[val] = const_name;
        }
    }
    next;
}
{
    line = $0;
    gsub(/^[ \t]+|[ \t\r]+$/, "", line);
    if (line == "" || line ~ /^#/ || index(line, "=") == 0) {
        next;
    }
    eq = index(line, "=");
    key = substr(line, 1, eq - 1);
    gsub(/^[ \t]+|[ \t]+$/, "", key);
    if (key == "" || (key in seen)) {
        next;
    }
    seen[key] = 1;
    if (key in existing) {
        const_name = existing[key];
    } else {
        const_name = toupper(key);
        gsub(/\./, "_", const_name);
        gsub(/[^A-Z0-9_]/, "_", const_name);
    }
    print "    String " const_name " = \"" key "\";"
}
' "$OUTPUT_FILE" "$PROPERTIES_FILE" | LC_ALL=C sort >> "$TMP_FILE"

{
    echo "}"
} >> "$TMP_FILE"

mv "$TMP_FILE" "$OUTPUT_FILE"
echo "成功生成 I18nKeys.java 到: $OUTPUT_FILE"
