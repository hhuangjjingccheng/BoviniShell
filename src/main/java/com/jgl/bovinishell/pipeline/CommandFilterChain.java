package com.jgl.bovinishell.pipeline;

/**
 * 命令过滤器推进链接口。
 */
public interface CommandFilterChain {

    /**
     * 推进执行链中的下一个过滤器
     *
     * @param context 当前命令执行上下文
     */
    void doFilter(CommandExecutionContext context);
}
