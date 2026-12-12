package com.jgl.bovinishell.core.event;

import java.util.List;

public class SendCommandEvent {
    private final String command;
    private final Target target;
    private final List<String> targetFolders;

    public SendCommandEvent(String command, Target target) {
        this(command, target, List.of());
    }

    public SendCommandEvent(String command, Target target, List<String> targetFolders) {
        this.command = command;
        this.target = target;
        this.targetFolders = targetFolders != null ? List.copyOf(targetFolders) : List.of();
    }

    public String getCommand() {
        return command;
    }

    public Target getTarget() {
        return target;
    }

    public List<String> getTargetFolders() {
        return targetFolders;
    }

    public enum Target {
        CURRENT_SESSION,
        FOLDER_SESSIONS,
        ALL_SESSIONS
    }
}
