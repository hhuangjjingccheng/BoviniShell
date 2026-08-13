package com.jgl.bovinishell.core.event;

public class SendCommandEvent {
    public enum Target {
        CURRENT_SESSION,
        FOLDER_SESSIONS,
        ALL_SESSIONS
    }

    private final String command;
    private final Target target;

    public SendCommandEvent(String command, Target target) {
        this.command = command;
        this.target = target;
    }

    public String getCommand() {
        return command;
    }

    public Target getTarget() {
        return target;
    }
}
