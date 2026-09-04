package com.jgl.bovinishell.pipeline;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.event.SendCommandEvent;

import java.util.List;

/**
 * 命令执行管道服务接口 (Command Pipeline)。
 */
public interface CommandPipeline {

    /**
     * 注册过滤器
     */
    void addFilter(CommandFilter filter);

    /**
     * 获取当前所有已注册过滤器
     */
    List<CommandFilter> getFilters();

    /**
     * 传入上下文并执行完整过滤管道
     *
     * @param context 执行上下文
     * @return 经过管道处理后的上下文
     */
    CommandExecutionContext execute(CommandExecutionContext context);

    /**
     * 快捷执行
     *
     * @param rawCommand    原始命令
     * @param target        发送目标
     * @param sessionConfig 当前会话配置
     * @return 最终上下文
     */
    default CommandExecutionContext execute(String rawCommand, SendCommandEvent.Target target, SessionConfig sessionConfig) {
        CommandExecutionContext context = new CommandExecutionContext(rawCommand, target, sessionConfig);
        return execute(context);
    }
}
