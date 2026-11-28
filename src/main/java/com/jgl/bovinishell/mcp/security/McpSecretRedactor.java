package com.jgl.bovinishell.mcp.security;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MCP 输出敏感凭据自动脱敏器。
 * <p>
 * 在命令输出、终端屏幕读取与 SFTP 文件读取结果返回外部 AI 模型前，
 * 自动识别并脱敏私钥块、云厂商 AK、API Key、Bearer Token 及常见明文密码键值对，防止服务器凭据外泄。
 */
public final class McpSecretRedactor {

    private static final String REDACTED = "[REDACTED_BY_BOVINISHELL]";

    private record RedactRule(Pattern pattern, String replacement) {
    }

    private static final List<RedactRule> RULES = List.of(
            // 1. PEM 私钥整块脱敏（RSA / EC / OPENSSH / DSA / PRIVATE KEY）
            new RedactRule(
                    Pattern.compile(
                            "-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----",
                            Pattern.MULTILINE),
                    "-----BEGIN PRIVATE KEY-----\n" + REDACTED + "\n-----END PRIVATE KEY-----"
            ),
            // 2. AWS Access Key ID (AKIA / ASIA)
            new RedactRule(
                    Pattern.compile("\\b((?:AKIA|ASIA)[0-9A-Z]{16})\\b"),
                    REDACTED
            ),
            // 3. 常见 API Key / Token 前缀（OpenAI/Anthropic sk-、GitHub ghp_/gho_/github_pat_、GitLab glpat-、Slack xoxb-/xoxp-）
            new RedactRule(
                    Pattern.compile("\\b(sk-(?:proj-|ant-)?[A-Za-z0-9_-]{20,}|gh[po]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|glpat-[A-Za-z0-9_-]{20,}|xox[baprs]-[A-Za-z0-9-]{16,})\\b"),
                    REDACTED
            ),
            // 4. Authorization: Bearer <token>
            new RedactRule(
                    Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{16,}"),
                    "$1" + REDACTED
            ),
            // 5. 常见环境变量/配置文件中的密码、密钥、Token 赋值（保留键名，仅脱敏值）
            new RedactRule(
                    Pattern.compile("(?i)(\\b(?:[A-Z0-9_.-]*(?:password|passwd|pwd|secret|api[_-]?key|access[_-]?key|auth[_-]?token|private[_-]?key|db_pass))\\b\\s*[:=]\\s*[\"']?)([^\\s\"',;}{]{4,})([\"']?)"),
                    "$1" + REDACTED + "$3"
            ),
            // 6. 数据库 / Redis 带明文密码的连接串 (mysql://user:pass@host, redis://:pass@host)
            new RedactRule(
                    Pattern.compile("(?i)((?:mysql|postgres|postgresql|mongodb|mongodb\\+srv|redis|rediss|amqp|amqps)://[^\\s:/@]*:)([^\\s/@]{3,})(@)"),
                    "$1" + REDACTED + "$3"
            )
    );

    private McpSecretRedactor() {
    }

    /**
     * 对即将返回给 AI 客户端的文本执行敏感凭据脱敏。
     *
     * @param input 原始输出文本
     * @return 脱敏后的安全文本
     */
    public static String redact(String input) {
        if (input == null || input.isEmpty()) {
            return input == null ? "" : input;
        }
        String current = input;
        for (RedactRule rule : RULES) {
            Matcher matcher = rule.pattern().matcher(current);
            if (matcher.find()) {
                current = matcher.replaceAll(rule.replacement());
            }
        }
        return current;
    }

    /**
     * 检测文本中是否包含已知敏感凭据模式。
     */
    public static boolean containsSecret(String input) {
        if (input == null || input.isEmpty()) {
            return false;
        }
        for (RedactRule rule : RULES) {
            if (rule.pattern().matcher(input).find()) {
                return true;
            }
        }
        return false;
    }
}
