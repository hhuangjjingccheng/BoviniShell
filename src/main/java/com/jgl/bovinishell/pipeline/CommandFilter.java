package com.jgl.bovinishell.pipeline;

/**
 * 命令过滤器责任链接口 (Chain of Responsibility Pattern)。
 */
public interface CommandFilter {

    /**
     * 过滤器执行优先级（数值越大执行优先级越高，越早执行）
     */
    default int getOrder() {
        return 0;
    }

    /**
     * 处理命令上下文并传递执行链
     *
     * @param context 当前命令执行上下文
     * @param chain   过滤器执行链
     */
    void doFilter(CommandExecutionContext context, CommandFilterChain chain);
}
