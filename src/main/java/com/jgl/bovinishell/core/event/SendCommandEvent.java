package com.jgl.bovinishell.core.event;

/**
 * 发送命令事件。
 * 当用户通过多端执行面板发送命令时发布。
 */
public class SendCommandEvent {
    
    /**
     * 命令发送目标枚举。
     */
    public enum Target {
        CURRENT_SESSION,
        FOLDER_SESSIONS,
        ALL_SESSIONS
    }

    private final String command;
    private final Target target;

    /**
     * 构造发送命令事件。
     *
     * @param command 要发送的命令内容
     * @param target  命令的执行目标范围
     */
    public SendCommandEvent(String command, Target target) {
        this.command = command;
        this.target = target;
    }

    /**
     * 获取要发送的命令内容。
     *
     * @return 命令字符串
     */
    public String getCommand() {
        return command;
    }

    /**
     * 获取命令的执行目标范围。
     *
     * @return 执行目标枚举值
     */
    public Target getTarget() {
        return target;
    }
}
