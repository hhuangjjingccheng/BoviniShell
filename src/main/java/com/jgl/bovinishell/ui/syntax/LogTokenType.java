package com.jgl.bovinishell.ui.syntax;

/**
 * SRE 运维日志语法高亮词法类型 ({@code LogTokenType})。
 */
public enum LogTokenType {
    /** 分隔线 (──── / ====) */
    SEPARATOR,
    /** 时间戳 ([2026-12-04 09:22:36.478]) */
    TIMESTAMP,
    /** 正常 / 成功状态 ([INFO], [OK], [ALLOWED]) */
    LEVEL_INFO,
    /** 警告 / 拦截 / 慢调用 ([WARN], [UNAUTHORIZED], [DRAFT], [SLOW], [NOTIFICATION]) */
    LEVEL_WARN,
    /** 错误 / 阻断 ([ERROR], [TOOL_ERROR], [BLOCKED], ✖ ...) */
    LEVEL_ERROR,
    /** 事件分类标签 ([SERVER_RPC], [CLIENT_RPC], [HTTP_AUTH], [SERVER_START] 等) */
    CATEGORY,
    /** 耗时标签 ([26ms]) */
    DURATION,
    /** 区块标题 (▸ COMMAND:, ◂ OUTPUT, meta :, INPUT:, OUTPUT:) */
    SECTION_LABEL,
    /** 结构化元数据键 (method=, target=, host=, traceId=, turnId=, reason=) */
    META_KEY,
    /** 重要目标值 (target / host 值) */
    TARGET_VALUE,
    /** 弱化辅助符 (|, 统计括号等) */
    DIM,
    /** 正文默认文本 */
    DEFAULT
}
