package com.jgl.bovinishell.mcp.security;

/**
 * MCP 四级安全护栏审批策略枚举。
 * <p>
 * 对标企业级堡垒机与 AI 安全网关规范，控制外部或内置 AI 对远程服务器的操作权限边界。
 */
public enum McpSecurityPolicy {
    /**
     * 只读观察模式：仅允许只读探测命令与非敏感文件读取，拦截一切修改与写操作。
     */
    READ_ONLY,

    /**
     * 草稿审阅模式（生产主力推荐）：只读探测自动放行，修改类命令自动填入终端草稿区（不按回车）交由人工核对后执行；写文件需人工确认。
     */
    DRAFT_ONLY,

    /**
     * 协同审批模式（默认推荐）：只读探测自动放行，修改与写操作弹出可视化风险审批框（支持临时租约与 Diff 预览），高危操作直接阻断。
     */
    GUARDED,

    /**
     * 自动托管模式：自动放行只读与常规修改操作（生产环境、高危指令与高敏系统路径仍强制降级为人工审批），阻断命中高危黑名单的毁灭性指令。
     */
    AUTO_APPROVE;

    /**
     * 返回当前策略的权限开放等级（数值越小越严格，用于准确判定策略降级）。
     *
     * @return 0=READ_ONLY, 1=DRAFT_ONLY, 2=GUARDED, 3=AUTO_APPROVE
     */
    public int privilegeRank() {
        return switch (this) {
            case READ_ONLY -> 0;
            case DRAFT_ONLY -> 1;
            case GUARDED -> 2;
            case AUTO_APPROVE -> 3;
        };
    }

    /**
     * 判断当前策略是否严格比 {@code previous} 更严格（即发生权限降级）。
     */
    public boolean isDowngradeFrom(McpSecurityPolicy previous) {
        return previous != null && this.privilegeRank() < previous.privilegeRank();
    }

    /**
     * 根据配置字符串安全解析安全策略枚举（默认回退为 GUARDED）。
     *
     * @param value 配置字符串
     * @return 匹配的 McpSecurityPolicy 枚举值
     */
    public static McpSecurityPolicy fromString(String value) {
        if (value == null || value.isBlank()) {
            return GUARDED;
        }
        String normalized = value.trim().toUpperCase();
        for (McpSecurityPolicy policy : values()) {
            if (policy.name().equals(normalized)) {
                return policy;
            }
        }
        return GUARDED;
    }

    /**
     * 尝试解析可选的策略覆盖值（为空或无效时返回 {@code null}，表示跟随全局默认策略）。
     *
     * @param value 可选策略字符串
     * @return 解析后的策略枚举，或 {@code null}
     */
    public static McpSecurityPolicy fromOptionalString(String value) {
        if (value == null || value.isBlank() || "INHERIT".equalsIgnoreCase(value.trim()) || "GLOBAL".equalsIgnoreCase(value.trim())) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        for (McpSecurityPolicy policy : values()) {
            if (policy.name().equals(normalized)) {
                return policy;
            }
        }
        return null;
    }
}
