package com.jgl.bovinishell.core.event;

public class CheckSessionEvent {
    private final SendCommandEvent.Target target;
    private boolean hasSession = false;

    public CheckSessionEvent(SendCommandEvent.Target target) {
        this.target = target;
    }

    public SendCommandEvent.Target getTarget() {
        return target;
    }

    public boolean isHasSession() {
        return hasSession;
    }

    public void setHasSession(boolean hasSession) {
        this.hasSession = hasSession;
    }
}
