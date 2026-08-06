package com.jgl.bovinishell.core.event;

public class TerminalErrorDetectedEvent {
    private final String ip;
    private final String errorContext;
    private final String errorSummary;

    public TerminalErrorDetectedEvent(String ip, String errorContext, String errorSummary) {
        this.ip = ip;
        this.errorContext = errorContext;
        this.errorSummary = errorSummary;
    }

    public String getIp() {
        return ip;
    }

    public String getErrorContext() {
        return errorContext;
    }

    public String getErrorSummary() {
        return errorSummary;
    }
}
