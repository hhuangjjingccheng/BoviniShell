package com.jgl.bovinishell.mcp.security;

/**
 * MCP 三级安全护栏审批策略枚举。
 * <p>
 * 对标开源安全网关设计，控制外部或内置 AI 对远程服务器的操作权限边界。
 */
public enum McpSecurityPolicy {
    /**
     * 只读观察模式：仅允许只读探测命令与文件读取，拦截一切修改与写操作。
     */
    READ_ONLY,

    /**
     * 协同审批模式（默认推荐）：只读探测自动放行，修改与写操作弹出人工确认框，高危操作直接阻断。
     */
    GUARDED,

    /**
     * 自动托管模式：自动放行只读与常规修改操作，仅阻断命中高危黑名单的毁灭性指令。
     */
    AUTO_APPROVE;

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
}
