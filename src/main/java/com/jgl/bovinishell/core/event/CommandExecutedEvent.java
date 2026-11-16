package com.jgl.bovinishell.core.event;

/**
 * 终端命令执行完成广播事件 (CommandExecutedEvent)。
 * <p>
 * 当用户在本地或 SSH 终端交互式键入并提交一行命令时派发，
 * 供自动补全记录器、审计流以及历史记录仓储消费。
 */
public class CommandExecutedEvent {
    private final String command;

    public CommandExecutedEvent(String command) {
        this.command = command;
    }

    public String getCommand() {
        return command;
    }
}
