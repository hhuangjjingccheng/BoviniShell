package com.jgl.bovinishell.event;

public class CommandExecutedEvent {
    private final String command;

    public CommandExecutedEvent(String command) {
        this.command = command;
    }

    public String getCommand() {
        return command;
    }
}
