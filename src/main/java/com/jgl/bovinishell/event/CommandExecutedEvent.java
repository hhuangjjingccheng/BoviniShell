package com.jgl.bovinishell.event;

/**
 * 终端命令执行完成广播事件（兼容别名）。
 *
 * @deprecated 建议直接引用统一事件包 {@link com.jgl.bovinishell.core.event.CommandExecutedEvent}
 */
@Deprecated
public class CommandExecutedEvent extends com.jgl.bovinishell.core.event.CommandExecutedEvent {
    public CommandExecutedEvent(String command) {
        super(command);
    }
}
