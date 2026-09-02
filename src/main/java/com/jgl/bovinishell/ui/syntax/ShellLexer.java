package com.jgl.bovinishell.ui.syntax;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shell 脚本高性能词法分析器 (ShellLexer)
 * <p>
 * 为命令编辑器提供类似 IntelliJ IDEA 的 Shell 语法高亮分词支持。
 */
public final class ShellLexer {

    private static final Set<String> KEYWORDS = new HashSet<>(Arrays.asList(
            "if", "then", "else", "elif", "fi", "case", "esac", "for", "select",
            "while", "until", "do", "done", "in", "function", "time", "return",
            "exit", "local", "export", "readonly", "declare", "typeset", "break", "continue"
    ));

    private static final Set<String> BUILTINS = new HashSet<>(Arrays.asList(
            "echo", "printf", "read", "cd", "pwd", "pushd", "popd", "dirs", "source",
            "exec", "eval", "trap", "shift", "test", "true", "false", "alias",
            "unalias", "set", "unset", "shopt", "type", "which", "command", "builtin",
            "wait", "sleep", "kill", "killall", "ps", "jobs", "bg", "fg", "disown",
            "history", "clear", "ls", "ll", "la", "grep", "egrep", "fgrep", "cat",
            "sed", "awk", "find", "xargs", "mkdir", "rmdir", "rm", "cp", "mv",
            "touch", "chmod", "chown", "chgrp", "ln", "tar", "gzip", "gunzip", "zip",
            "unzip", "curl", "wget", "ssh", "scp", "sftp", "rsync", "sudo", "su",
            "head", "tail", "less", "more", "cut", "sort", "uniq", "wc", "tee",
            "df", "du", "free", "top", "htop", "systemctl", "journalctl", "service",
            "docker", "docker-compose", "git", "make", "cmake", "mvn", "gradle",
            "npm", "yarn", "pnpm", "python", "python3", "node", "java", "javac"
    ));

    private ShellLexer() {
    }

    /**
     * 对 Shell 脚本全文或行进行词法分词
     *
     * @param text 待分词的 Shell 代码
     * @return 分词生成的 Token 列表
     */
    public static List<ShellToken> tokenize(String text) {
        List<ShellToken> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }

        int len = text.length();
        int i = 0;
        boolean lastTokenWasFunctionKeyword = false;

        while (i < len) {
            char c = text.charAt(i);

            // 1. 忽略空白字符
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }

            // 2. 单行注释与 Shebang (# 开头直到行尾)
            if (c == '#') {
                int start = i;
                while (i < len && text.charAt(i) != '\n') {
                    i++;
                }
                tokens.add(new ShellToken(ShellTokenType.COMMENT, start, i));
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 3. 单引号字面量 ('...')
            if (c == '\'') {
                int start = i++;
                while (i < len && text.charAt(i) != '\'') {
                    i++;
                }
                if (i < len && text.charAt(i) == '\'') {
                    i++;
                }
                tokens.add(new ShellToken(ShellTokenType.STRING, start, i));
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 4. 双引号字面量 ("...")：支持嵌套变量高亮识别
            if (c == '"') {
                int quoteStart = i++;
                int segStart = quoteStart;
                while (i < len && text.charAt(i) != '"') {
                    if (text.charAt(i) == '\\' && i + 1 < len) {
                        i += 2;
                        continue;
                    }
                    if (text.charAt(i) == '$') {
                        if (i > segStart) {
                            tokens.add(new ShellToken(ShellTokenType.STRING, segStart, i));
                        }
                        int varStart = i++;
                        if (i < len && text.charAt(i) == '{') {
                            while (i < len && text.charAt(i) != '}') {
                                i++;
                            }
                            if (i < len && text.charAt(i) == '}') {
                                i++;
                            }
                        } else if (i < len && (Character.isDigit(text.charAt(i)) || "@*#?$!-0_".indexOf(text.charAt(i)) >= 0)) {
                            i++;
                        } else {
                            while (i < len && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
                                i++;
                            }
                        }
                        tokens.add(new ShellToken(ShellTokenType.VARIABLE, varStart, i));
                        segStart = i;
                        continue;
                    }
                    i++;
                }
                if (i < len && text.charAt(i) == '"') {
                    i++;
                }
                if (i > segStart) {
                    tokens.add(new ShellToken(ShellTokenType.STRING, segStart, i));
                }
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 5. 独立变量 ($VAR, ${VAR}, $1, $#, $@, $(cmd) 等)
            if (c == '$') {
                int start = i++;
                if (i < len && text.charAt(i) == '{') {
                    while (i < len && text.charAt(i) != '}') {
                        i++;
                    }
                    if (i < len && text.charAt(i) == '}') {
                        i++;
                    }
                } else if (i < len && text.charAt(i) == '(') {
                    if (i + 1 < len && text.charAt(i + 1) == '(') {
                        i += 2;
                        while (i < len - 1 && !(text.charAt(i) == ')' && text.charAt(i + 1) == ')')) {
                            i++;
                        }
                        if (i < len - 1) i += 2;
                    } else {
                        i++;
                        while (i < len && text.charAt(i) != ')') {
                            i++;
                        }
                        if (i < len && text.charAt(i) == ')') {
                            i++;
                        }
                    }
                } else if (i < len && (Character.isDigit(text.charAt(i)) || "@*#?$!-0_".indexOf(text.charAt(i)) >= 0)) {
                    i++;
                } else {
                    while (i < len && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
                        i++;
                    }
                }
                tokens.add(new ShellToken(ShellTokenType.VARIABLE, start, i));
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 6. 数字字面量 (0, 1, 100, 0x1F)
            if (Character.isDigit(c)) {
                int start = i++;
                boolean isHex = false;
                if (c == '0' && i < len && (text.charAt(i) == 'x' || text.charAt(i) == 'X')) {
                    isHex = true;
                    i++;
                }
                while (i < len) {
                    char ch = text.charAt(i);
                    if (isHex && ((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F'))) {
                        i++;
                    } else if (!isHex && (Character.isDigit(ch) || ch == '.')) {
                        i++;
                    } else {
                        break;
                    }
                }
                if (i < len && (Character.isLetter(text.charAt(i)) || text.charAt(i) == '-' || text.charAt(i) == '_')) {
                    while (i < len && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '-' || text.charAt(i) == '_' || text.charAt(i) == '.')) {
                        i++;
                    }
                    tokens.add(new ShellToken(ShellTokenType.DEFAULT, start, i));
                } else {
                    tokens.add(new ShellToken(ShellTokenType.NUMBER, start, i));
                }
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 7. 操作符与标点符号 (|, &&, ||, ;, (), {}, [], >, >>, =, += 等)
            if ("|&;()[]{}=<>".indexOf(c) >= 0) {
                int start = i++;
                if (i < len) {
                    char next = text.charAt(i);
                    if ((c == '|' && next == '|') || (c == '&' && next == '&') ||
                            (c == ';' && next == ';') || (c == '>' && next == '>') ||
                            (c == '<' && next == '<') || (c == '[' && next == '[') ||
                            (c == ']' && next == ']') || (c == '+' && next == '=')) {
                        i++;
                    }
                }
                tokens.add(new ShellToken(ShellTokenType.OPERATOR, start, i));
                lastTokenWasFunctionKeyword = false;
                continue;
            }

            // 8. 词法单元 (标识符、关键字、内置命令、函数声明)
            int start = i;
            while (i < len) {
                char ch = text.charAt(i);
                if (Character.isWhitespace(ch) || "#'\"$|&;()[]{}=<>".indexOf(ch) >= 0) {
                    break;
                }
                i++;
            }
            String word = text.substring(start, i);

            // 判断是否为函数声明: 前一个 Token 为 function 或紧随 ()
            int lookAhead = i;
            while (lookAhead < len && (text.charAt(lookAhead) == ' ' || text.charAt(lookAhead) == '\t')) {
                lookAhead++;
            }
            boolean isFollowedByParens = (lookAhead + 1 < len && text.charAt(lookAhead) == '(' && text.charAt(lookAhead + 1) == ')');

            if (lastTokenWasFunctionKeyword || isFollowedByParens) {
                tokens.add(new ShellToken(ShellTokenType.FUNCTION_DECL, start, i));
                lastTokenWasFunctionKeyword = false;
            } else if (KEYWORDS.contains(word)) {
                tokens.add(new ShellToken(ShellTokenType.KEYWORD, start, i));
                lastTokenWasFunctionKeyword = "function".equals(word);
            } else if (BUILTINS.contains(word)) {
                tokens.add(new ShellToken(ShellTokenType.BUILTIN, start, i));
                lastTokenWasFunctionKeyword = false;
            } else {
                tokens.add(new ShellToken(ShellTokenType.DEFAULT, start, i));
                lastTokenWasFunctionKeyword = false;
            }
        }
        return tokens;
    }
}
