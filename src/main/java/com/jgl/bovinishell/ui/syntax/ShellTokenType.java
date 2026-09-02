package com.jgl.bovinishell.ui.syntax;

/**
 * Shell 脚本语法标记类型 (ShellTokenType)
 * <p>
 * 对应 IntelliJ IDEA 的 Shell 语法高亮分词体系。
 */
public enum ShellTokenType {
    /** Shebang 与注释 (# 注释) */
    COMMENT,
    /** 语法关键字 (if, then, else, fi, for, do, done, case, esac, exit, return, etc.) */
    KEYWORD,
    /** 内置命令与常用系统工具 (echo, printf, ls, grep, cat, cd, etc.) */
    BUILTIN,
    /** 字符串字面量 ("...", '...') */
    STRING,
    /** 变量与特殊参数 ($VAR, ${VAR}, $1, $#, $@, $?, etc.) */
    VARIABLE,
    /** 函数声明 (usage(), my_func()) */
    FUNCTION_DECL,
    /** 数字字面量 (0, 1, 100, 0755) */
    NUMBER,
    /** 操作符与括号分隔符 (|, &&, ||, ;, {, }, (, ), [, ], >>, etc.) */
    OPERATOR,
    /** 普通参数与默认文本 */
    DEFAULT
}
