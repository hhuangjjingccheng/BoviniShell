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

{
    echo "package com.jgl.bovinishell.config;"
    echo ""
    echo "/**"
    echo " * 基于 messages.properties 自动生成的多语言键值常量。"
    echo " * 请勿直接手动编辑此文件。如有新增词条，请运行 sh/generate_i18n_keys.sh 重新生成。"
    echo " */"
    echo "public interface I18nKeys {"
} > "$OUTPUT_FILE"

# 提取键名，忽略注释和空行，转换为大写常量
awk -F '=' '
NF > 0 && $1 !~ /^#/ {
    # 取等号前面的键名并去除空格
    key = $1;
    gsub(/^[ \t]+|[ \t]+$/, "", key);
    
    # 将 key 保存到原始变量
    orig_key = key;
    
    # 转换为大写并替换点号为下划线
    const_name = toupper(key);
    gsub(/\./, "_", const_name);
    # 替换非字母数字下划线为空字符
    gsub(/[^A-Z0-9_]/, "_", const_name);
    
    print "    String " const_name " = \"" orig_key "\";"
}
' "$PROPERTIES_FILE" | sort >> "$OUTPUT_FILE"

{
    echo "}"
    echo ""
} >> "$OUTPUT_FILE"

echo "成功生成 I18nKeys.java 到: $OUTPUT_FILE"
