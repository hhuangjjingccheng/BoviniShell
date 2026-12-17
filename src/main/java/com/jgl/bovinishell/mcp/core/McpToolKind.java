package com.jgl.bovinishell.mcp.core;

/**
 * MCP 工具的粗粒度副作用与安全分类。
 * <p>
 * 由 {@link McpExecutionGate} 在单门禁前置校验阶段使用，确保任何新接入或既有工具
 * 均无法绕过 {@code READ_ONLY} 等全局安全边界。
 */
public enum McpToolKind {
    /**
     * 纯只读探测与查询工具（无状态修改副作用）
     */
    READ,

    /**
     * 非交互式命令执行工具（内部结合风险分类器动态区分只读探测与变更操作）
     */
    EXEC,

    /**
     * 可见交互式 PTY 终端输入注入工具（可能命中交互式编辑器或确认提示，READ_ONLY 下严禁放行）
     */
    PTY_INPUT,

    /**
     * 混合文件操作工具（如 SFTP 兼具 list/read 只读与 write/mkdir 写入能力，按动作细粒度仲裁）
     */
    FILE_OPERATION,

    /**
     * GUI 会话建连或界面状态变更工具（如打开新连接标签页、唤起远程文件编辑器，READ_ONLY 下禁止）
     */
    SESSION_MUTATE,

    /**
     * 本地知识库或配置写入工具（如保存 Runbook，READ_ONLY 下禁止）
     */
    LOCAL_WRITE
}
