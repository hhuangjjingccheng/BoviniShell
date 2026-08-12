package com.jgl.bovinishell.event;

/**
 * 命令执行完毕后发布的事件对象。
 * 用于在事件总线中传递被执行的具体命令内容。
 */
public class CommandExecutedEvent {
    private final String command;

    /**
     * 构造命令执行事件。
     *
     * @param command 执行的具体命令字符串
     */
    public CommandExecutedEvent(String command) {
        this.command = command;
    }

    /**
     * 获取所执行的命令内容。
     *
     * @return 执行的具体命令字符串
     */
    public String getCommand() {
        return command;
    }
}
