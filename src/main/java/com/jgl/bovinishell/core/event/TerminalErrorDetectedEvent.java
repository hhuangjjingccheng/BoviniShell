package com.jgl.bovinishell.core.event;

/**
 * 终端错误检测事件。
 * 当终端发生错误时，将发布此事件以供其他组件监听处理。
 */
public class TerminalErrorDetectedEvent {
    private final String ip;
    private final String errorContext;
    private final String errorSummary;

    /**
     * 构造函数，初始化终端错误检测事件。
     *
     * @param ip 发生错误的终端 IP 地址
     * @param errorContext 错误的上下文内容
     * @param errorSummary 错误的摘要信息
     */
    public TerminalErrorDetectedEvent(String ip, String errorContext, String errorSummary) {
        this.ip = ip;
        this.errorContext = errorContext;
        this.errorSummary = errorSummary;
    }

    /**
     * 获取发生错误的终端 IP 地址。
     *
     * @return 终端 IP 地址
     */
    public String getIp() {
        return ip;
    }

    /**
     * 获取错误的上下文内容。
     *
     * @return 错误上下文字符串
     */
    public String getErrorContext() {
        return errorContext;
    }

    /**
     * 获取错误的摘要信息。
     *
     * @return 错误摘要字符串
     */
    public String getErrorSummary() {
        return errorSummary;
    }
}
